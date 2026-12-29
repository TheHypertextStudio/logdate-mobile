package app.logdate.server.oauth

import io.github.aakira.napier.Napier
import studio.hypertext.atproto.pds.AuthorizationCodeTokenRequest
import studio.hypertext.atproto.pds.AuthorizationDecisionRequest
import studio.hypertext.atproto.pds.AuthorizationPrompt
import studio.hypertext.atproto.pds.OAuthRevokeRequest
import studio.hypertext.atproto.pds.OAuthTokenResponse
import studio.hypertext.atproto.pds.PdsOAuthService
import studio.hypertext.atproto.pds.PushedAuthorizationRequest
import studio.hypertext.atproto.pds.PushedAuthorizationResponse
import studio.hypertext.atproto.pds.RefreshTokenGrantRequest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Stores PAR requests, authorization codes, and refresh tokens for the server OAuth flow.
 */
class OAuthAuthorizationService(
    private val clientMetadataResolver: OAuthClientMetadataResolver,
    private val dpopVerifier: OAuthDpopVerifier,
    private val accessTokenService: OAuthAccessTokenService,
    private val nonceService: OAuthNonceService,
    private val authorizationServerIssuer: String,
    private val runtimeStateRepository: OAuthRuntimeStateRepository = InMemoryOAuthRuntimeStateRepository(),
    private val clock: Clock = Clock.System,
    private val secureRandom: SecureRandom = SecureRandom(),
    private val trustedClientIds: Set<String> = emptySet(),
    private val usedCodeChallenges: OAuthReplayStore = InMemoryOAuthReplayStore(clock),
    private val permissionSetResolver: OAuthPermissionSetResolver = OAuthPermissionSetResolver.bundled(),
) : PdsOAuthService,
    OAuthGrantRevoker {
    private val refreshTokenService =
        OAuthRefreshTokenService(
            clientMetadataResolver = clientMetadataResolver,
            dpopVerifier = dpopVerifier,
            accessTokenService = accessTokenService,
            nonceService = nonceService,
            authorizationServerIssuer = authorizationServerIssuer,
            runtimeStateRepository = runtimeStateRepository,
            clock = clock,
            secureRandom = secureRandom,
            refreshTokenLifetime = ::refreshTokenLifetime,
        )

    /**
     * Validates and stores a pushed authorization request.
     */
    suspend fun createPushedAuthorizationRequest(
        clientId: String,
        redirectUri: String,
        scope: String,
        responseType: String,
        codeChallenge: String,
        codeChallengeMethod: String,
        state: String?,
        loginHint: String?,
        clientAssertionType: String? = null,
        clientAssertion: String? = null,
        dpopProof: String,
        htu: String,
    ): PushedAuthorizationResponse {
        if (responseType != "code") {
            throw OAuthInvalidRequestException("response_type must be code")
        }
        if (codeChallenge.isBlank()) {
            throw OAuthInvalidRequestException("code_challenge is required")
        }
        if (codeChallengeMethod != "S256") {
            throw OAuthInvalidRequestException("code_challenge_method must be S256")
        }
        val requestedScopes = OAuthScopes.parse(scope)
        if (OAuthScopes.ATPROTO !in requestedScopes) {
            throw OAuthInvalidRequestException("scope must include atproto")
        }

        // The proof is checked before the client's metadata is fetched, so a request that cannot
        // prove possession of a key never makes the server fetch anything.
        val proof = dpopVerifier.verify(dpopProof, method = "POST", htu = htu).getOrElse { throw it }
        val authenticatedClient =
            clientMetadataResolver
                .authenticateClient(
                    clientId = clientId,
                    clientAssertionType = clientAssertionType,
                    clientAssertion = clientAssertion,
                    authorizationServerIssuer = authorizationServerIssuer,
                ).getOrElse { throw it }
        val clientMetadata = authenticatedClient.metadata
        if (!clientMetadata.supportsRedirect(redirectUri)) {
            throw OAuthInvalidClientException("redirect_uri is not declared by the client metadata")
        }
        val declaredScopes = clientMetadata.scopeSet()
        if (declaredScopes.isNotEmpty() && !declaredScopes.containsAll(requestedScopes)) {
            throw OAuthInvalidClientException("Requested scopes exceed the client metadata document scope")
        }

        if (!usedCodeChallenges.firstUse("pkce:${codeChallenge.trim()}", CODE_CHALLENGE_MEMORY)) {
            throw OAuthInvalidRequestException("code_challenge has already been used; generate a new PKCE verifier")
        }
        val requestUri = "urn:ietf:params:oauth:request_uri:${randomOAuthToken(secureRandom)}"
        runtimeStateRepository.saveAuthorizationRequest(
            StoredAuthorizationRequest(
                requestUri = requestUri,
                clientId = clientId,
                clientName = clientMetadata.client_name ?: clientId,
                redirectUri = redirectUri,
                scope = OAuthScopes.granted(requestedScopes, permissionSetResolver).joinToString(" "),
                state = state?.trim()?.takeIf(String::isNotEmpty),
                loginHint = loginHint?.trim()?.takeIf(String::isNotEmpty),
                codeChallenge = codeChallenge.trim(),
                dpopKeyThumbprint = proof.keyThumbprint,
                clientAuthKeyId = authenticatedClient.clientKeyId,
                clientAuthKeyThumbprint = authenticatedClient.clientKeyThumbprint,
                expiresAt = clock.now() + REQUEST_URI_TTL,
                clientLogoUri = clientMetadata.logo_uri,
            ),
        )
        purgeExpiredStateIfDue()
        return PushedAuthorizationResponse(
            requestUri = requestUri,
            expiresInSeconds = REQUEST_URI_TTL.inWholeSeconds,
            dpopNonce = nonceService.currentNonce(),
        )
    }

    /**
     * Returns prompt details for a stored authorization request.
     */
    suspend fun describeAuthorizationRequest(requestUri: String): AuthorizationPrompt {
        val stored = runtimeStateRepository.requireValidRequest(requestUri, clock)
        return AuthorizationPrompt(
            requestUri = stored.requestUri,
            clientId = stored.clientId,
            clientName = stored.clientName,
            redirectUri = stored.redirectUri,
            scope = stored.scope,
            state = stored.state,
            loginHint = stored.loginHint,
        )
    }

    /**
     * Approves or denies the stored authorization request.
     */
    suspend fun completeAuthorization(
        requestUri: String,
        subjectDid: String,
        subjectHandle: String,
        approved: Boolean,
    ): String {
        val stored = runtimeStateRepository.requireValidRequest(requestUri, clock)
        runtimeStateRepository.claimAuthorizationRequest(requestUri)

        if (!loginHintMatches(stored.loginHint, subjectDid = subjectDid, subjectHandle = subjectHandle)) {
            throw OAuthInvalidRequestException("login_hint does not match the authenticated account")
        }
        if (!approved) return deniedRedirect(stored)

        val code = randomOAuthToken(secureRandom)
        runtimeStateRepository.saveAuthorizationCode(
            StoredAuthorizationCode(
                code = oauthStorageKey(code),
                clientId = stored.clientId,
                redirectUri = stored.redirectUri,
                subjectDid = subjectDid,
                subjectHandle = subjectHandle,
                scope = stored.scope,
                codeChallenge = stored.codeChallenge,
                dpopKeyThumbprint = stored.dpopKeyThumbprint,
                clientAuthKeyId = stored.clientAuthKeyId,
                clientAuthKeyThumbprint = stored.clientAuthKeyThumbprint,
                expiresAt = clock.now() + AUTHORIZATION_CODE_TTL,
                grantedAt = clock.now(),
                clientName = stored.clientName,
                clientLogoUri = stored.clientLogoUri,
            ),
        )
        return appendQuery(
            stored.redirectUri,
            buildMap {
                put("code", code)
                stored.state?.let { put("state", it) }
                put("iss", authorizationServerIssuer)
            },
        )
    }

    /**
     * Denies the stored authorization request without a signed-in account and returns the
     * client's redirect carrying `error=access_denied`.
     *
     * Only the browser that started the request knows its `request_uri`, and denying it affects
     * nothing else, so cancelling does not need a sign-in.
     */
    suspend fun denyAuthorization(requestUri: String): String {
        val stored = runtimeStateRepository.requireValidRequest(requestUri, clock)
        runtimeStateRepository.claimAuthorizationRequest(requestUri)
        return deniedRedirect(stored)
    }

    private fun deniedRedirect(stored: StoredAuthorizationRequest): String =
        appendQuery(
            stored.redirectUri,
            buildMap {
                put("error", "access_denied")
                stored.state?.let { put("state", it) }
                put("iss", authorizationServerIssuer)
            },
        )

    /**
     * Exchanges an authorization code for a DPoP-bound token pair.
     */
    suspend fun exchangeAuthorizationCode(
        code: String,
        redirectUri: String,
        clientId: String,
        codeVerifier: String,
        clientAssertionType: String? = null,
        clientAssertion: String? = null,
        dpopProof: String,
        htu: String,
    ): OAuthTokenResponse {
        val stored =
            runtimeStateRepository
                .takeAuthorizationCode(oauthStorageKey(code))
                ?.takeIf { clock.now() < it.expiresAt }
                ?: throw OAuthInvalidGrantException("Authorization code is invalid or expired")
        if (stored.clientId != clientId || stored.redirectUri != redirectUri) {
            throw OAuthInvalidGrantException("Authorization code does not match the client or redirect_uri")
        }
        val authenticatedClient =
            clientMetadataResolver
                .authenticateClient(
                    clientId = clientId,
                    clientAssertionType = clientAssertionType,
                    clientAssertion = clientAssertion,
                    authorizationServerIssuer = authorizationServerIssuer,
                ).getOrElse { throw it }
        authenticatedClient.requireBinding(
            keyId = stored.clientAuthKeyId,
            keyThumbprint = stored.clientAuthKeyThumbprint,
        )
        if (pkceChallenge(codeVerifier) != stored.codeChallenge) {
            throw OAuthInvalidGrantException("code_verifier did not match the authorization request")
        }

        val proof =
            dpopVerifier
                .verify(
                    proof = dpopProof,
                    method = "POST",
                    htu = htu,
                    nonceChallenge = nonceService.challenge(),
                ).getOrElse { throw it }
        if (proof.keyThumbprint != stored.dpopKeyThumbprint) {
            throw OAuthInvalidGrantException("DPoP key did not match the original pushed authorization request")
        }

        val issued =
            accessTokenService.issueAccessToken(
                subjectDid = stored.subjectDid,
                clientId = stored.clientId,
                scope = stored.scope,
                keyThumbprint = proof.keyThumbprint,
            )
        val refreshToken = randomOAuthToken(secureRandom)
        val saved =
            runtimeStateRepository.saveGrantedRefreshToken(
                StoredRefreshToken(
                    token = oauthStorageKey(refreshToken),
                    clientId = stored.clientId,
                    subjectDid = stored.subjectDid,
                    scope = stored.scope,
                    dpopKeyThumbprint = proof.keyThumbprint,
                    clientAuthKeyId = stored.clientAuthKeyId,
                    clientAuthKeyThumbprint = stored.clientAuthKeyThumbprint,
                    expiresAt = clock.now() + refreshTokenLifetime(stored.clientId),
                    grantedAt = stored.grantedAt,
                    clientName = stored.clientName,
                    clientLogoUri = stored.clientLogoUri,
                ),
            )
        if (!saved) throw OAuthInvalidGrantException("The account revoked this grant")
        return OAuthTokenResponse(
            access_token = issued.token,
            token_type = "DPoP",
            expires_in = issued.expiresInSeconds,
            refresh_token = refreshToken,
            sub = stored.subjectDid,
            scope = stored.scope,
        )
    }

    /**
     * Exchanges a refresh token for a new DPoP-bound token pair.
     */
    suspend fun exchangeRefreshToken(
        refreshToken: String,
        clientId: String,
        clientAssertionType: String? = null,
        clientAssertion: String? = null,
        dpopProof: String,
        htu: String,
    ): OAuthTokenResponse =
        refreshTokenService.exchangeRefreshToken(
            refreshToken = refreshToken,
            clientId = clientId,
            clientAssertionType = clientAssertionType,
            clientAssertion = clientAssertion,
            dpopProof = dpopProof,
            htu = htu,
        )

    /**
     * Revokes [refreshToken]. Repeated revocations are treated as success.
     */
    suspend fun revokeRefreshToken(
        refreshToken: String,
        clientId: String,
        clientAssertionType: String? = null,
        clientAssertion: String? = null,
        dpopProof: String,
        htu: String,
    ) {
        refreshTokenService.revokeRefreshToken(
            refreshToken = refreshToken,
            clientId = clientId,
            clientAssertionType = clientAssertionType,
            clientAssertion = clientAssertion,
            dpopProof = dpopProof,
            htu = htu,
        )
    }

    /**
     * Returns the currently valid server nonce for DPoP responses.
     */
    override fun nonce(): String = nonceService.currentNonce()

    override suspend fun createPushedAuthorizationRequest(request: PushedAuthorizationRequest): Result<PushedAuthorizationResponse> =
        runCatching {
            createPushedAuthorizationRequest(
                clientId = request.clientId,
                redirectUri = request.redirectUri,
                scope = request.scope,
                responseType = request.responseType,
                codeChallenge = request.codeChallenge,
                codeChallengeMethod = request.codeChallengeMethod,
                state = request.state,
                loginHint = request.loginHint,
                clientAssertionType = request.clientAssertionType,
                clientAssertion = request.clientAssertion,
                dpopProof = request.dpopProof,
                htu = request.htu,
            )
        }

    override fun loadAuthorizationPrompt(requestUri: String): Result<AuthorizationPrompt> =
        runCatching { kotlinx.coroutines.runBlocking { describeAuthorizationRequest(requestUri) } }

    override fun completeAuthorization(request: AuthorizationDecisionRequest): Result<String> =
        runCatching {
            kotlinx.coroutines.runBlocking {
                completeAuthorization(
                    requestUri = request.requestUri,
                    subjectDid = request.subjectDid,
                    subjectHandle = request.subjectHandle,
                    approved = request.approved,
                )
            }
        }

    override suspend fun exchangeAuthorizationCode(request: AuthorizationCodeTokenRequest): Result<OAuthTokenResponse> =
        runCatching {
            exchangeAuthorizationCode(
                code = request.code,
                redirectUri = request.redirectUri,
                clientId = request.clientId,
                codeVerifier = request.codeVerifier,
                clientAssertionType = request.clientAssertionType,
                clientAssertion = request.clientAssertion,
                dpopProof = request.dpopProof,
                htu = request.htu,
            )
        }

    override suspend fun exchangeRefreshToken(request: RefreshTokenGrantRequest): Result<OAuthTokenResponse> =
        runCatching {
            exchangeRefreshToken(
                refreshToken = request.refreshToken,
                clientId = request.clientId,
                clientAssertionType = request.clientAssertionType,
                clientAssertion = request.clientAssertion,
                dpopProof = request.dpopProof,
                htu = request.htu,
            )
        }

    override suspend fun revokeRefreshToken(request: OAuthRevokeRequest): Result<Unit> =
        runCatching {
            revokeRefreshToken(
                refreshToken = request.refreshToken,
                clientId = request.clientId,
                clientAssertionType = request.clientAssertionType,
                clientAssertion = request.clientAssertion,
                dpopProof = request.dpopProof,
                htu = request.htu,
            )
        }

    /**
     * Revokes every refresh token issued for [subjectDid], so no app can keep acting for the
     * account once its access tokens expire. Returns how many were revoked.
     */
    override suspend fun revokeAllForSubject(subjectDid: String): Int {
        val revoked = runtimeStateRepository.revokeRefreshTokensForSubject(subjectDid, clock.now())
        Napier.i("Revoked $revoked OAuth refresh tokens for an account")
        return revoked
    }

    /**
     * Lists active third-party Atmosphere app grants for [subjectDid], grouped by client ID.
     */
    suspend fun listActiveGrantsForSubject(subjectDid: String): List<ActiveOAuthGrantSummary> =
        runtimeStateRepository.listActiveGrantsForSubject(subjectDid, clock.now())

    /**
     * Revokes every active refresh token and unredeemed code for [clientId] on [subjectDid].
     */
    suspend fun revokeClientForSubject(
        subjectDid: String,
        clientId: String,
    ): Int {
        val revoked = runtimeStateRepository.revokeClientForSubject(subjectDid, clientId, clock.now())
        Napier.i("Revoked $revoked OAuth refresh tokens for client $clientId")
        return revoked
    }

    /**
     * Deletes expired requests, codes and refresh tokens at most once per
     * [RUNTIME_STATE_PURGE_INTERVAL]. New requests are what fill the store, so they also empty it.
     * A failed purge is logged and retried at the next interval; it never fails the request.
     */
    private suspend fun purgeExpiredStateIfDue() {
        val now = clock.now()
        val due = nextPurgeAt.get()
        if (now < due || !nextPurgeAt.compareAndSet(due, now + RUNTIME_STATE_PURGE_INTERVAL)) return
        try {
            val removed = runtimeStateRepository.purgeExpired(now)
            if (removed > 0) Napier.i("Removed $removed expired OAuth authorization requests, codes and refresh tokens")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.w("Could not remove expired OAuth authorization state", error)
        }
    }

    private fun refreshTokenLifetime(clientId: String) =
        if (clientId in trustedClientIds) TRUSTED_REFRESH_TOKEN_TTL else UNTRUSTED_REFRESH_TOKEN_TTL

    private val nextPurgeAt = AtomicReference(Instant.DISTANT_PAST)

    private companion object {
        private val RUNTIME_STATE_PURGE_INTERVAL = 10.minutes
        private val REQUEST_URI_TTL = 5.minutes
        private val AUTHORIZATION_CODE_TTL = 1.minutes
        private val TRUSTED_REFRESH_TOKEN_TTL = 30.days
        private val UNTRUSTED_REFRESH_TOKEN_TTL = 14.days
        private val CODE_CHALLENGE_MEMORY = 1.hours
    }
}
