package app.logdate.server.oauth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class OAuthClientMetadataLogoUriTest {
    @Test
    fun `sanitizeClientLogoUri accepts valid https urls up to max length`() {
        val valid = "https://viewer.example.com/assets/logo.png?size=128"
        assertEquals(valid, sanitizeClientLogoUri(valid))
        assertEquals(valid, sanitizeClientLogoUri("  $valid  "))

        val prefix = "https://viewer.example.com/"
        val exactMax = prefix + "a".repeat(MAX_CLIENT_LOGO_URI_LENGTH - prefix.length)
        assertEquals(MAX_CLIENT_LOGO_URI_LENGTH, exactMax.length)
        assertEquals(exactMax, sanitizeClientLogoUri(exactMax))
    }

    @Test
    fun `sanitizeClientLogoUri rejects invalid schemes userinfo control chars and oversized urls`() {
        val oversized = "https://viewer.example.com/" + "a".repeat(MAX_CLIENT_LOGO_URI_LENGTH)
        val rejected =
            listOf(
                null,
                "",
                "   ",
                "http://viewer.example.com/logo.png",
                "javascript:alert(1)",
                "data:image/png;base64,iVBORw0KGgo=",
                "ftp://viewer.example.com/logo.png",
                "/relative/logo.png",
                "https:///logo.png",
                "https:opaque",
                "https://user:pass@viewer.example.com/logo.png",
                "https://user@viewer.example.com/logo.png",
                "https://viewer.example.com/logo\n.png",
                "https://viewer.example.com/logo\u0000.png",
                "https://viewer.example.com/logo\u007f.png",
                "https://viewer.example.com/logo image.png",
                "https://",
                oversized,
            )

        rejected.forEach { candidate ->
            assertNull(sanitizeClientLogoUri(candidate), "Expected rejected logo_uri: $candidate")
        }
    }

    @Test
    fun `resolver preserves valid logo_uri and drops invalid or absent logo_uri without failing`() =
        runTest {
            val validLogo = "https://good.example.com/icon.png"
            val bodies =
                mapOf(
                    "https://good.example.com/client.json" to
                        clientMetadataJson(
                            clientId = "https://good.example.com/client.json",
                            redirectUri = "https://good.example.com/callback",
                            logoUri = "  $validLogo  ",
                        ),
                    "https://bad.example.com/client.json" to
                        clientMetadataJson(
                            clientId = "https://bad.example.com/client.json",
                            redirectUri = "https://bad.example.com/callback",
                            logoUri = "javascript:alert(1)",
                        ),
                    "https://http.example.com/client.json" to
                        clientMetadataJson(
                            clientId = "https://http.example.com/client.json",
                            redirectUri = "https://http.example.com/callback",
                            logoUri = "http://http.example.com/icon.png",
                        ),
                    "https://none.example.com/client.json" to
                        clientMetadataJson(
                            clientId = "https://none.example.com/client.json",
                            redirectUri = "https://none.example.com/callback",
                        ),
                )
            val resolver =
                OAuthClientMetadataResolver(
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                respond(
                                    content = bodies.getValue(request.url.toString()),
                                    status = HttpStatusCode.OK,
                                    headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            },
                        ),
                )

            assertEquals(validLogo, resolver.resolve("https://good.example.com/client.json").getOrThrow().logo_uri)
            assertNull(resolver.resolve("https://bad.example.com/client.json").getOrThrow().logo_uri)
            assertNull(resolver.resolve("https://http.example.com/client.json").getOrThrow().logo_uri)
            assertNull(resolver.resolve("https://none.example.com/client.json").getOrThrow().logo_uri)
        }

    @Test
    fun `summarizeActiveGrants picks most recent valid logoUri and sanitizes invalid stored values`() {
        val now = Instant.parse("2026-12-29T00:00:00Z")
        val clientId = "https://app.example.com/client.json"
        val older =
            StoredRefreshToken(
                token = "t1",
                clientId = clientId,
                subjectDid = "did:plc:alice",
                scope = "atproto",
                dpopKeyThumbprint = "tp1",
                clientAuthKeyId = null,
                clientAuthKeyThumbprint = null,
                expiresAt = now + 30.minutes,
                grantedAt = now - 20.minutes,
                clientName = "Old Name",
                clientLogoUri = "https://app.example.com/old.png",
            )
        val newerInvalid =
            older.copy(
                token = "t2",
                grantedAt = now - 5.minutes,
                clientName = "New Name",
                clientLogoUri = "javascript:alert(1)",
            )

        val summary = listOf(older, newerInvalid).summarizeActiveGrants().single()
        assertEquals("New Name", summary.clientName)
        assertEquals("https://app.example.com/old.png", summary.clientLogoUri)
    }

    @Test
    fun `authorization code exchange propagates validated clientLogoUri through refresh rotation`() =
        runTest {
            val clock = MutableClock(Instant.parse("2026-12-29T00:00:00Z"))
            val clientId = "https://viewer.example.com/client.json"
            val redirectUri = "https://viewer.example.com/callback"
            val logoUri = "https://viewer.example.com/logo.png"
            val repo = InMemoryOAuthRuntimeStateRepository()
            val resolver =
                OAuthClientMetadataResolver(
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = clientMetadataJson(clientId, redirectUri, logoUri = logoUri),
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
                    runtimeStateRepository = repo,
                    clock = clock,
                )
            val key = generateP256KeyPair()
            val verifier = "verifier-logo-uri-test"

            val par =
                service.createPushedAuthorizationRequest(
                    clientId = clientId,
                    redirectUri = redirectUri,
                    scope = "atproto",
                    responseType = "code",
                    codeChallenge = pkceChallenge(verifier),
                    codeChallengeMethod = "S256",
                    state = "s1",
                    loginHint = null,
                    dpopProof = createDpopProof(key, "POST", "https://logdate.app/oauth/par", iat = clock.now().epochSeconds),
                    htu = "https://logdate.app/oauth/par",
                )
            assertEquals(logoUri, repo.findAuthorizationRequest(par.requestUri)?.clientLogoUri)

            val redirect =
                service.completeAuthorization(
                    requestUri = par.requestUri,
                    subjectDid = "did:plc:alice",
                    subjectHandle = "alice.logdate.app",
                    approved = true,
                )
            val code = redirect.substringAfter("code=").substringBefore('&')
            val initialTokens =
                service.exchangeAuthorizationCode(
                    code = code,
                    redirectUri = redirectUri,
                    clientId = clientId,
                    codeVerifier = verifier,
                    dpopProof =
                        createDpopProof(
                            key,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )
            assertEquals(logoUri, repo.findRefreshToken(oauthStorageKey(initialTokens.refresh_token))?.clientLogoUri)

            val refreshed =
                service.exchangeRefreshToken(
                    refreshToken = initialTokens.refresh_token,
                    clientId = clientId,
                    dpopProof =
                        createDpopProof(
                            key,
                            "POST",
                            "https://logdate.app/oauth/token",
                            nonce = service.nonce(),
                            iat = clock.now().epochSeconds,
                        ),
                    htu = "https://logdate.app/oauth/token",
                )
            assertEquals(logoUri, repo.findRefreshToken(oauthStorageKey(refreshed.refresh_token))?.clientLogoUri)
            assertEquals(logoUri, service.listActiveGrantsForSubject("did:plc:alice").single().clientLogoUri)
        }
}
