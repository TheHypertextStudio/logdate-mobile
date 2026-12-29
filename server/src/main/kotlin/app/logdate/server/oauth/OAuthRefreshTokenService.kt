package app.logdate.server.oauth

import studio.hypertext.atproto.pds.OAuthTokenResponse
import java.security.SecureRandom
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Handles refresh-token exchange, rotation, and revocation for [OAuthAuthorizationService].
 */
internal class OAuthRefreshTokenService(
    private val clientMetadataResolver: OAuthClientMetadataResolver,
    private val dpopVerifier: OAuthDpopVerifier,
    private val accessTokenService: OAuthAccessTokenService,
    private val nonceService: OAuthNonceService,
    private val authorizationServerIssuer: String,
    private val runtimeStateRepository: OAuthRuntimeStateRepository,
    private val clock: Clock,
    private val secureRandom: SecureRandom,
    private val refreshTokenLifetime: (String) -> Duration,
) {
    suspend fun exchangeRefreshToken(
        refreshToken: String,
        clientId: String,
        clientAssertionType: String?,
        clientAssertion: String?,
        dpopProof: String,
        htu: String,
    ): OAuthTokenResponse {
        val stored =
            runtimeStateRepository
                .findRefreshToken(oauthStorageKey(refreshToken))
                ?.takeIf { it.revokedAt == null && clock.now() < it.expiresAt }
                ?: throw OAuthInvalidGrantException("Refresh token is invalid or expired")
        if (stored.clientId != clientId) {
            throw OAuthInvalidGrantException("Refresh token does not belong to this client")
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

        val proof =
            dpopVerifier
                .verify(
                    proof = dpopProof,
                    method = "POST",
                    htu = htu,
                    nonceChallenge = nonceService.challenge(),
                ).getOrElse { throw it }
        if (proof.keyThumbprint != stored.dpopKeyThumbprint) {
            throw OAuthInvalidGrantException("Refresh token DPoP key did not match the original grant")
        }

        val issued =
            accessTokenService.issueAccessToken(
                subjectDid = stored.subjectDid,
                clientId = stored.clientId,
                scope = stored.scope,
                keyThumbprint = stored.dpopKeyThumbprint,
            )
        val rotatedRefreshToken = rotate(refreshToken, stored)
        return OAuthTokenResponse(
            access_token = issued.token,
            token_type = "DPoP",
            expires_in = issued.expiresInSeconds,
            refresh_token = rotatedRefreshToken,
            sub = stored.subjectDid,
            scope = stored.scope,
        )
    }

    suspend fun revokeRefreshToken(
        refreshToken: String,
        clientId: String,
        clientAssertionType: String?,
        clientAssertion: String?,
        dpopProof: String,
        htu: String,
    ) {
        val stored = runtimeStateRepository.findRefreshToken(oauthStorageKey(refreshToken)) ?: return
        if (stored.clientId != clientId) {
            throw OAuthInvalidGrantException("Refresh token does not belong to this client")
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

        val proof =
            dpopVerifier
                .verify(
                    proof = dpopProof,
                    method = "POST",
                    htu = htu,
                    nonceChallenge = nonceService.challenge(),
                ).getOrElse { throw it }
        if (proof.keyThumbprint != stored.dpopKeyThumbprint) {
            throw OAuthInvalidGrantException("Refresh token DPoP key did not match the original grant")
        }

        runtimeStateRepository.revokeRefreshToken(oauthStorageKey(refreshToken), clock.now())
    }

    /**
     * Replaces [refreshToken] with a new one and returns it. The read of [stored] may be stale:
     * another refresh or a revocation can land after it, so the rotation re-checks everything and
     * replaces the token in one transaction. The caller only returns tokens when this succeeds.
     */
    private suspend fun rotate(
        refreshToken: String,
        stored: StoredRefreshToken,
    ): String {
        val rotatedRefreshToken = randomOAuthToken(secureRandom)
        val rotated =
            runtimeStateRepository.rotateRefreshToken(
                oldToken = oauthStorageKey(refreshToken),
                replacement =
                    stored.copy(
                        token = oauthStorageKey(rotatedRefreshToken),
                        expiresAt = clock.now() + refreshTokenLifetime(stored.clientId),
                        revokedAt = null,
                    ),
                now = clock.now(),
            )
        if (!rotated) throw OAuthInvalidGrantException("Refresh token is invalid or expired")
        return rotatedRefreshToken
    }
}
