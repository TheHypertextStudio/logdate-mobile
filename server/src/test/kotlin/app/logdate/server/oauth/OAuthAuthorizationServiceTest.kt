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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Core flow tests for [OAuthAuthorizationService].
 */
class OAuthAuthorizationServiceTest {
    @Test
    fun `authorization service completes pushed auth code refresh and revoke flow`() =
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
                                            extraRedirectUris = listOf("$redirectUri?mode=1"),
                                        ),
                                    status = HttpStatusCode.OK,
                                    headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            },
                        ),
                    clock = clock,
                )
            val nonceService = OAuthNonceService(clock = clock)
            val keyService = OAuthKeyService()
            val accessTokenService = OAuthAccessTokenService(OAuthConfig(issuer = "https://logdate.app"), keyService, clock)
            val dpopVerifier = OAuthDpopVerifier(clock = clock)
            val service =
                OAuthAuthorizationService(
                    clientMetadataResolver = resolver,
                    dpopVerifier = dpopVerifier,
                    accessTokenService = accessTokenService,
                    nonceService = nonceService,
                    authorizationServerIssuer = "https://logdate.app",
                    clock = clock,
                )
            val clientKeyPair = generateP256KeyPair()

            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-81"),
                    codeChallengeMethod = "S256",
                    state = "state-123",
                    loginHint = "alice.logdate.app",
                    dpopProof = createDpopProof(clientKeyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val prompt = service.describeAuthorizationRequest(par.requestUri)
            val redirect =
                service.completeAuthorization(
                    requestUri = par.requestUri,
                    subjectDid = "did:plc:alice123",
                    subjectHandle = "alice.logdate.app",
                    approved = true,
                )
            val code = redirect.substringAfter("code=").substringBefore('&')

            assertEquals("Journal Viewer", prompt.clientName)
            assertEquals("state-123", prompt.state)
            assertTrue(par.dpopNonce.isNotBlank())
            assertTrue(service.nonce().isNotBlank())

            val token =
                service.exchangeAuthorizationCode(
                    code = code,
                    redirectUri = redirectUri,
                    clientId = clientId,
                    codeVerifier = "example-verifier-81",
                    dpopProof =
                        createDpopProof(
                            clientKeyPair,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )
            val validatedAccessToken = accessTokenService.validateAccessToken(token.access_token)
            val refreshed =
                service.exchangeRefreshToken(
                    refreshToken = token.refresh_token,
                    clientId = clientId,
                    dpopProof =
                        createDpopProof(
                            clientKeyPair,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )

            assertEquals("did:plc:alice123", token.sub)
            assertEquals("did:plc:alice123", validatedAccessToken?.subjectDid)
            assertNotEquals(token.refresh_token, refreshed.refresh_token)

            service.revokeRefreshToken(
                refreshToken = refreshed.refresh_token,
                clientId = clientId,
                dpopProof =
                    createDpopProof(
                        clientKeyPair,
                        "POST",
                        "https://logdate.app/oauth/revoke",
                        nonce = service.nonce(),
                        iat = clock.now().epochSeconds,
                    ),
                htu = "https://logdate.app/oauth/revoke",
            )
            service.revokeRefreshToken(
                refreshToken = refreshed.refresh_token,
                clientId = clientId,
                dpopProof =
                    createDpopProof(
                        clientKeyPair,
                        "POST",
                        "https://logdate.app/oauth/revoke",
                        nonce = service.nonce(),
                        iat = clock.now().epochSeconds,
                    ),
                htu = "https://logdate.app/oauth/revoke",
            )
        }

    @Test
    fun `authorization service binds confidential client assertions across par token refresh and revoke`() =
        kotlinx.coroutines.test.runTest {
            val clock = MutableClock(Instant.parse("2026-03-08T00:00:00Z"))
            val clientId = "https://viewer.example.com/client.json"
            val redirectUri = "https://viewer.example.com/callback"
            val confidentialClientKey = generateP256KeyPair()
            val otherClientKey = generateP256KeyPair()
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
                                            tokenEndpointAuthMethod = "private_key_jwt",
                                            tokenEndpointAuthSigningAlg = "ES256",
                                            jwksJson = clientJwksJson(confidentialClientKey),
                                        ),
                                    status = HttpStatusCode.OK,
                                    headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            },
                        ),
                    clock = clock,
                )
            val nonceService = OAuthNonceService(clock = clock)
            val keyService = OAuthKeyService()
            val accessTokenService = OAuthAccessTokenService(OAuthConfig(issuer = "https://logdate.app"), keyService, clock)
            val service =
                OAuthAuthorizationService(
                    clientMetadataResolver = resolver,
                    dpopVerifier = OAuthDpopVerifier(clock = clock),
                    accessTokenService = accessTokenService,
                    nonceService = nonceService,
                    authorizationServerIssuer = "https://logdate.app",
                    clock = clock,
                )
            val dpopKeyPair = generateP256KeyPair()

            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-216"),
                    codeChallengeMethod = "S256",
                    state = "confidential-state",
                    loginHint = "alice.logdate.app",
                    clientAssertionType = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                    clientAssertion =
                        createClientAssertion(
                            keyPair = confidentialClientKey,
                            clientId = clientId,
                            audience = "https://logdate.app",
                            iat = clock.now().epochSeconds,
                            jti = "par-assertion",
                        ),
                    dpopProof =
                        createDpopProof(
                            dpopKeyPair,
                            "POST",
                            "https://logdate.app/oauth/par",
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/par",
                )
            val redirect =
                service.completeAuthorization(
                    requestUri = par.requestUri,
                    subjectDid = "did:plc:alice123",
                    subjectHandle = "alice.logdate.app",
                    approved = true,
                )
            val code = redirect.substringAfter("code=").substringBefore('&')

            val token =
                service.exchangeAuthorizationCode(
                    code = code,
                    redirectUri = redirectUri,
                    clientId = clientId,
                    codeVerifier = "example-verifier-216",
                    clientAssertionType = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                    clientAssertion =
                        createClientAssertion(
                            keyPair = confidentialClientKey,
                            clientId = clientId,
                            audience = "https://logdate.app",
                            iat = clock.now().epochSeconds,
                            jti = "token-assertion",
                        ),
                    dpopProof =
                        createDpopProof(
                            dpopKeyPair,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )
            val refreshed =
                service.exchangeRefreshToken(
                    refreshToken = token.refresh_token,
                    clientId = clientId,
                    clientAssertionType = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                    clientAssertion =
                        createClientAssertion(
                            keyPair = confidentialClientKey,
                            clientId = clientId,
                            audience = "https://logdate.app",
                            iat = clock.now().epochSeconds,
                            jti = "refresh-assertion",
                        ),
                    dpopProof =
                        createDpopProof(
                            dpopKeyPair,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )
            val wrongRefreshClient =
                runCatching {
                    service.exchangeRefreshToken(
                        refreshToken = refreshed.refresh_token,
                        clientId = clientId,
                        clientAssertionType = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                        clientAssertion =
                            createClientAssertion(
                                keyPair = otherClientKey,
                                clientId = clientId,
                                audience = "https://logdate.app",
                                iat = clock.now().epochSeconds,
                                jti = "wrong-refresh-assertion",
                            ),
                        dpopProof =
                            createDpopProof(
                                dpopKeyPair,
                                "POST",
                                "https://logdate.app/oauth/token",
                                nonce = service.nonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/token",
                    )
                }.exceptionOrNull()

            service.revokeRefreshToken(
                refreshToken = refreshed.refresh_token,
                clientId = clientId,
                clientAssertionType = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer",
                clientAssertion =
                    createClientAssertion(
                        keyPair = confidentialClientKey,
                        clientId = clientId,
                        audience = "https://logdate.app",
                        iat = clock.now().epochSeconds,
                        jti = "revoke-assertion",
                    ),
                dpopProof =
                    createDpopProof(
                        dpopKeyPair,
                        "POST",
                        "https://logdate.app/oauth/revoke",
                        nonce = service.nonce(),
                        iat = clock.now().epochSeconds,
                    ),
                htu = "https://logdate.app/oauth/revoke",
            )

            assertEquals("did:plc:alice123", token.sub)
            assertEquals("did:plc:alice123", refreshed.sub)
            assertIs<OAuthInvalidClientException>(wrongRefreshClient)
        }
}
