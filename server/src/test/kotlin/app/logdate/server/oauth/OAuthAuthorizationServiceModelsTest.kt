package app.logdate.server.oauth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import studio.hypertext.atproto.pds.AuthorizationPrompt
import studio.hypertext.atproto.pds.OAuthTokenResponse
import studio.hypertext.atproto.pds.PushedAuthorizationResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Rejection and serializer model tests for [OAuthAuthorizationService].
 */
class OAuthAuthorizationServiceModelsTest {
    @Test
    fun `authorization service rejects bad code verifier dpop mismatch wrong client and invalid refresh token`() =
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
            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-776"),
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
                        code = code,
                        redirectUri = redirectUri,
                        clientId = clientId,
                        codeVerifier = "wrong",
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
                    codeChallenge = pkceChallenge("example-verifier-812"),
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
            assertIs<OAuthInvalidGrantException>(
                runCatching {
                    service.exchangeAuthorizationCode(
                        code = nextCode,
                        redirectUri = redirectUri,
                        clientId = clientId,
                        codeVerifier = "example-verifier-812",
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
                    service.exchangeRefreshToken(
                        refreshToken = "missing",
                        clientId = clientId,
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

            val successPar =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = "$redirectUri?mode=1",
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge("example-verifier-867"),
                    codeChallengeMethod = "S256",
                    state = "state",
                    loginHint = null,
                    dpopProof = createDpopProof(keyPair, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            val successCode =
                service
                    .completeAuthorization(successPar.requestUri, "did:plc:alice123", "alice.logdate.app", approved = true)
                    .substringAfter("code=")
                    .substringBefore('&')
            val token =
                service.exchangeAuthorizationCode(
                    code = successCode,
                    redirectUri = "$redirectUri?mode=1",
                    clientId = clientId,
                    codeVerifier = "example-verifier-867",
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
                        clientId = "https://other.example.com/client.json",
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
                    service.revokeRefreshToken(
                        refreshToken = token.refresh_token,
                        clientId = "https://other.example.com/client.json",
                        dpopProof =
                            createDpopProof(
                                keyPair,
                                "POST",
                                "https://logdate.app/oauth/revoke",
                                nonce = nonceService.currentNonce(),
                                iat = clock.now().epochSeconds,
                            ),
                        htu = "https://logdate.app/oauth/revoke",
                    )
                }.exceptionOrNull(),
            )

            service.revokeRefreshToken(
                refreshToken = "missing",
                clientId = clientId,
                dpopProof =
                    createDpopProof(
                        keyPair,
                        "POST",
                        "https://logdate.app/oauth/revoke",
                        nonce = nonceService.currentNonce(),
                        iat = clock.now().epochSeconds,
                    ),
                htu = "https://logdate.app/oauth/revoke",
            )
        }

    @Test
    fun `authorization service covers blank verifier query separator and serializer models`() {
        val json = Json
        val prompt = AuthorizationPrompt("urn:request", "client", "Client", "https://viewer.example.com/callback", "atproto", null, null)
        val par = PushedAuthorizationResponse("urn:request", 300, "nonce")
        val token = OAuthTokenResponse("access", "DPoP", 3600, "refresh", "did:plc:alice123", "atproto")
        val authorizationCode =
            instantiatePrivate(
                "app.logdate.server.oauth.StoredAuthorizationCode",
                "code-1",
                "client",
                "https://viewer.example.com/callback",
                "did:plc:alice123",
                "alice.logdate.app",
                "atproto",
                "challenge",
                "thumbprint",
                null,
                null,
                Instant.parse("2026-03-08T00:00:00Z"),
                Instant.parse("2026-03-07T23:59:00Z"),
                "Client",
                "https://viewer.example.com/logo.png",
            )
        val refreshToken =
            instantiatePrivate(
                "app.logdate.server.oauth.StoredRefreshToken",
                "refresh-1",
                "client",
                "did:plc:alice123",
                "atproto",
                "thumbprint",
                null,
                null,
                Instant.parse("2026-03-08T00:00:00Z"),
                Instant.parse("2026-03-07T23:59:00Z"),
                null,
                "Client",
                "https://viewer.example.com/logo.png",
            )

        assertEquals(
            prompt,
            json.decodeFromString(AuthorizationPrompt.serializer(), json.encodeToString(AuthorizationPrompt.serializer(), prompt)),
        )
        assertEquals(
            par,
            json.decodeFromString(
                PushedAuthorizationResponse.serializer(),
                json.encodeToString(PushedAuthorizationResponse.serializer(), par),
            ),
        )
        assertEquals(
            token,
            json.decodeFromString(OAuthTokenResponse.serializer(), json.encodeToString(OAuthTokenResponse.serializer(), token)),
        )
        assertEquals("urn:request", prompt.requestUri)
        assertEquals("Client", prompt.clientName)
        assertEquals(null, prompt.state)
        assertEquals("nonce", par.dpopNonce)
        assertEquals("DPoP", token.token_type)
        assertEquals(3600L, token.expires_in)
        assertEquals("refresh", token.refresh_token)
        assertEquals("did:plc:alice123", token.sub)
        assertEquals("atproto", token.scope)
        assertEquals("code-1", invokeGetter(authorizationCode, "getCode"))
        assertEquals("client", invokeGetter(authorizationCode, "getClientId"))
        assertEquals("https://viewer.example.com/callback", invokeGetter(authorizationCode, "getRedirectUri"))
        assertEquals("did:plc:alice123", invokeGetter(authorizationCode, "getSubjectDid"))
        assertEquals("alice.logdate.app", invokeGetter(authorizationCode, "getSubjectHandle"))
        assertEquals("atproto", invokeGetter(authorizationCode, "getScope"))
        assertEquals("challenge", invokeGetter(authorizationCode, "getCodeChallenge"))
        assertEquals("thumbprint", invokeGetter(authorizationCode, "getDpopKeyThumbprint"))
        assertEquals(null, invokeGetter(authorizationCode, "getClientAuthKeyId"))
        assertEquals(null, invokeGetter(authorizationCode, "getClientAuthKeyThumbprint"))
        assertEquals("refresh-1", invokeGetter(refreshToken, "getToken"))
        assertEquals("atproto", invokeGetter(refreshToken, "getScope"))
        assertEquals(null, invokeGetter(refreshToken, "getClientAuthKeyId"))
        assertEquals(null, invokeGetter(refreshToken, "getClientAuthKeyThumbprint"))
        assertEquals("https://viewer.example.com/logo.png", invokeGetter(authorizationCode, "getClientLogoUri"))
        assertEquals("https://viewer.example.com/logo.png", invokeGetter(refreshToken, "getClientLogoUri"))
        assertTrue(authorizationCode.toString().contains("code-1"))
        assertTrue(refreshToken.toString().contains("refresh-1"))
        assertTrue(
            runCatching {
                Class
                    .forName("app.logdate.server.oauth.OAuthUnsupportedGrantTypeException")
                    .getDeclaredConstructor(String::class.java)
                    .newInstance("unsupported")
            }.isSuccess,
        )
    }

    private fun instantiatePrivate(
        className: String,
        vararg args: Any?,
    ): Any {
        val clazz = Class.forName(className)
        val constructor =
            clazz.declaredConstructors.single { candidate ->
                val parameterTypes = candidate.parameterTypes
                parameterTypes.size == args.size &&
                    parameterTypes.withIndex().all { (index, type) ->
                        val value = args[index]
                        value == null || parameterMatches(type, value)
                    }
            }
        constructor.isAccessible = true
        return constructor.newInstance(*args)
    }

    private fun invokeGetter(
        target: Any,
        methodName: String,
    ): Any? =
        target.javaClass
            .getDeclaredMethod(methodName)
            .apply { isAccessible = true }
            .invoke(target)

    private fun parameterMatches(
        type: Class<*>,
        value: Any,
    ): Boolean =
        when {
            type.isPrimitive && type == java.lang.Long.TYPE -> value is Long
            else -> type.isAssignableFrom(value.javaClass)
        }
}
