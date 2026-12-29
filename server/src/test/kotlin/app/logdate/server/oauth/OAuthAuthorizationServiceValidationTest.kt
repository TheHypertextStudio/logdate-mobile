package app.logdate.server.oauth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Validation, denial, expiry, and DPoP binding tests for [OAuthAuthorizationService].
 */
class OAuthAuthorizationServiceValidationTest {
    @Test
    fun `authorization service handles denial expiry and validation failures`() =
        kotlinx.coroutines.test.runTest {
            val clock = MutableClock(Instant.parse("2026-03-08T00:00:00Z"))
            val clientId = "https://viewer.example.com/client.json"
            val redirectUri = "https://viewer.example.com/callback"
            val resolver =
                OAuthClientMetadataResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = clientMetadataJson(clientId = clientId, redirectUri = redirectUri, scope = "atproto profile"),
                                    status = HttpStatusCode.OK,
                                    headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            },
                        ),
                    clock = clock,
                )
            val service =
                OAuthAuthorizationService(
                    clientMetadataResolver = resolver,
                    dpopVerifier = OAuthDpopVerifier(clock = clock),
                    accessTokenService = OAuthAccessTokenService(OAuthConfig(issuer = "https://logdate.app"), OAuthKeyService(), clock),
                    nonceService = OAuthNonceService(clock = clock),
                    authorizationServerIssuer = "https://logdate.app",
                    clock = clock,
                )
            val keyPair = generateP256KeyPair()

            assertIs<OAuthInvalidRequestException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scope = "profile",
                        responseType = "token",
                        codeChallenge = "example-challenge-387",
                        codeChallengeMethod = "plain",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )

            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-403"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = "brie.logdate.app",
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val denial = service.completeAuthorization(par.requestUri, "did:plc:brie123", "brie.logdate.app", approved = false)
            assertTrue(denial.contains("access_denied"))

            val mismatchedLoginHint =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-419"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = "other.logdate.app",
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            assertIs<OAuthInvalidRequestException>(
                runCatching {
                    service.completeAuthorization(mismatchedLoginHint.requestUri, "did:plc:brie123", "brie.logdate.app", approved = true)
                }.exceptionOrNull(),
            )

            val expiringRequest =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-438"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = null,
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            clock.nowValue += 6.minutes
            assertIs<OAuthInvalidRequestException>(
                runCatching { service.describeAuthorizationRequest(expiringRequest.requestUri) }.exceptionOrNull(),
            )
        }

    @Test
    fun `authorization service validates request inputs codes and dpop refresh binding`() =
        kotlinx.coroutines.test.runTest {
            val clock = MutableClock(Instant.parse("2026-03-08T00:00:00Z"))
            val clientId = "https://viewer.example.com/client.json"
            val redirectUri = "https://viewer.example.com/callback"
            val resolver =
                OAuthClientMetadataResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content =
                                        clientMetadataJson(
                                            clientId = clientId,
                                            redirectUri = redirectUri,
                                            scope = "atproto profile",
                                        ),
                                    status = HttpStatusCode.OK,
                                    headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            },
                        ),
                    clock = clock,
                )
            val nonceService = OAuthNonceService(clock = clock)
            val service =
                OAuthAuthorizationService(
                    clientMetadataResolver = resolver,
                    dpopVerifier = OAuthDpopVerifier(clock = clock),
                    accessTokenService = OAuthAccessTokenService(OAuthConfig(issuer = "https://logdate.app"), OAuthKeyService(), clock),
                    nonceService = nonceService,
                    authorizationServerIssuer = "https://logdate.app",
                    clock = clock,
                )
            val keyPair = generateP256KeyPair()
            val otherKeyPair = generateP256KeyPair()

            assertIs<OAuthInvalidRequestException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scope = "atproto",
                        responseType = "code",
                        codeChallenge = " ",
                        codeChallengeMethod = "S256",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidRequestException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scope = "atproto",
                        responseType = "code",
                        codeChallenge = "example-challenge-512",
                        codeChallengeMethod = "plain",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidRequestException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scope = "profile",
                        responseType = "code",
                        codeChallenge = "example-challenge-528",
                        codeChallengeMethod = "S256",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidClientException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = "https://viewer.example.com/other",
                        scope = "atproto",
                        responseType = "code",
                        codeChallenge = "example-challenge-544",
                        codeChallengeMethod = "S256",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidClientException>(
                runCatching {
                    service.createPushedAuthorizationRequest(
                        clientId = clientId,
                        redirectUri = redirectUri,
                        scope = "atproto email",
                        responseType = "code",
                        codeChallenge = "example-challenge-560",
                        codeChallengeMethod = "S256",
                        state = null,
                        loginHint = null,
                        dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                        htu = "https://logdate.app/oauth/par",
                    )
                }.exceptionOrNull(),
            )

            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-576"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = null,
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val redirect = service.completeAuthorization(par.requestUri, "did:plc:alice123", "alice.logdate.app", approved = true)
            val code = redirect.substringAfter("code=").substringBefore('&')

            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.exchangeAuthorizationCode(
                        code = "missing",
                        redirectUri = redirectUri,
                        clientId = clientId,
                        codeVerifier = "example-verifier-576",
                        dpopProof =
                            createDpopProof(
                                keyPair,
                                "POST",
                                "https://logdate.app/oauth/token",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/token",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.exchangeAuthorizationCode(
                        code = code,
                        redirectUri = redirectUri,
                        clientId = clientId,
                        codeVerifier = " ",
                        dpopProof =
                            createDpopProof(
                                keyPair,
                                "POST",
                                "https://logdate.app/oauth/token",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/token",
                    )
                }.exceptionOrNull(),
            )
            val mismatchPar =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-630"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = null,
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val mismatchCode =
                service
                    .completeAuthorization(mismatchPar.requestUri, "did:plc:alice123", "alice.logdate.app", approved = true)
                    .substringAfter("code=")
                    .substringBefore('&')
            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.exchangeAuthorizationCode(
                        code = mismatchCode,
                        redirectUri = "https://viewer.example.com/other",
                        clientId = clientId,
                        codeVerifier = "example-verifier-630",
                        dpopProof =
                            createDpopProof(
                                keyPair,
                                "POST",
                                "https://logdate.app/oauth/token",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/token",
                    )
                }.exceptionOrNull(),
            )

            val nextPar =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-668"),
                    codeChallengeMethod = "S256",
                    state = null,
                    loginHint = null,
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val nextCode =
                service
                    .completeAuthorization(nextPar.requestUri, "did:plc:alice123", "alice.logdate.app", approved = true)
                    .substringAfter("code=")
                    .substringBefore('&')
            val token =
                service.exchangeAuthorizationCode(
                    code = nextCode,
                    redirectUri = redirectUri,
                    clientId = clientId,
                    codeVerifier = "example-verifier-668",
                    dpopProof =
                        createDpopProof(
                            keyPair,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = nonceService.currentNonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )

            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.exchangeRefreshToken(
                        refreshToken = token.refresh_token,
                        clientId = clientId,
                        dpopProof =
                            createDpopProof(
                                otherKeyPair,
                                "POST",
                                "https://logdate.app/oauth/token",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/token",
                    )
                }.exceptionOrNull(),
            )
            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.revokeRefreshToken(
                        refreshToken = token.refresh_token,
                        clientId = clientId,
                        dpopProof =
                            createDpopProof(
                                otherKeyPair,
                                "POST",
                                "https://logdate.app/oauth/revoke",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/revoke",
                    )
                }.exceptionOrNull(),
            )
        }
}
