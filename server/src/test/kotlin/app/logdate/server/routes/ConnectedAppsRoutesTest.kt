@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.routes

import app.logdate.server.AuthV1TestEnvironment
import app.logdate.server.auth.Account
import app.logdate.server.configureAuthV1TestApp
import app.logdate.server.oauth.OAuthClientMetadataResolver
import app.logdate.server.oauth.clientMetadataJson
import app.logdate.server.oauth.createDpopProof
import app.logdate.server.oauth.generateP256KeyPair
import app.logdate.server.oauth.publicJwk
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.KeyPair
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class ConnectedAppsRoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `lists active connected apps revokes one client and revokes all clients`() =
        testApplication {
            val env = configureWithClients()
            val (account, bearerToken) = createOwner(env, "alice")
            val did = requireNotNull(account.did)
            val handle = requireNotNull(account.handle)

            val grantA1 = issueGrant(env, APP_A, did, handle, "atproto")
            val grantA2 = issueGrant(env, APP_A, did, handle, "atproto transition:generic")
            val grantB = issueGrant(env, APP_B, did, handle, "atproto")

            val listResponse =
                client.get("/api/v1/identity/apps") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                }
            assertEquals(HttpStatusCode.OK, listResponse.status)
            assertEquals("no-store", listResponse.headers[HttpHeaders.CacheControl])
            val listed = json.decodeFromString<ConnectedAppsResponse>(listResponse.bodyAsText())
            assertTrue(listed.success)
            assertEquals(2, listed.data.size)
            val appAEntry = assertNotNull(listed.data.find { it.clientId == APP_A })
            assertEquals("Alpha Reader", appAEntry.clientName)
            assertEquals(APP_A_LOGO, appAEntry.clientLogoUri)
            assertEquals(2, appAEntry.sessionCount)
            assertEquals("atproto transition:generic", appAEntry.scope)
            val appBEntry = assertNotNull(listed.data.find { it.clientId == APP_B })
            assertEquals("Beta Writer", appBEntry.clientName)
            assertNull(appBEntry.clientLogoUri)
            assertEquals(1, appBEntry.sessionCount)

            val revokeA =
                client.post("/api/v1/identity/apps/revoke") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"clientId":"$APP_A"}""")
                }
            assertEquals(HttpStatusCode.OK, revokeA.status)
            val revokeADto = json.decodeFromString<RevokeConnectedAppResponse>(revokeA.bodyAsText())
            assertEquals(APP_A, revokeADto.data.clientId)
            assertEquals(2, revokeADto.data.revokedCount)

            // Both sessions of App A fail to refresh; App B still refreshes.
            assertEquals(HttpStatusCode.BadRequest, refresh(grantA1).status)
            assertEquals(HttpStatusCode.BadRequest, refresh(grantA2).status)
            val refreshB = refresh(grantB)
            assertEquals(HttpStatusCode.OK, refreshB.status, refreshB.bodyAsText())

            // Re-revoking App A is idempotent.
            val revokeAgain =
                client.post("/api/v1/identity/apps/revoke") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"clientId":"$APP_A"}""")
                }
            assertEquals(HttpStatusCode.OK, revokeAgain.status)
            assertEquals(0, json.decodeFromString<RevokeConnectedAppResponse>(revokeAgain.bodyAsText()).data.revokedCount)

            // Revoke all clears App B.
            val revokeAll =
                client.post("/api/v1/identity/apps/revoke-all") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                }
            assertEquals(HttpStatusCode.OK, revokeAll.status)
            assertEquals(1, json.decodeFromString<RevokeAllConnectedAppsResponse>(revokeAll.bodyAsText()).data.revokedCount)

            val afterRevokeAll =
                client.get("/api/v1/identity/apps") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                }
            assertEquals(emptyList(), json.decodeFromString<ConnectedAppsResponse>(afterRevokeAll.bodyAsText()).data)
        }

    @Test
    fun `rejects OAuth tokens DPoP auth and blank clientId`() =
        testApplication {
            val env = configureWithClients()
            val (account, bearerToken) = createOwner(env, "bob")
            val did = requireNotNull(account.did)
            val key = generateP256KeyPair()
            val oauthToken =
                env.oauthAccessTokenService
                    .issueAccessToken(
                        subjectDid = did,
                        clientId = APP_A,
                        scope = "atproto transition:generic",
                        keyThumbprint = env.oauthDpopVerifier.jwkThumbprint(publicJwk(key)),
                    ).token

            // Third-party OAuth token as DPoP rejected.
            val dpopList =
                client.get("/api/v1/identity/apps") {
                    header(HttpHeaders.Authorization, "DPoP $oauthToken")
                }
            assertEquals(HttpStatusCode.Unauthorized, dpopList.status)

            // Third-party OAuth token passed as Bearer rejected.
            val oauthBearerList =
                client.get("/api/v1/identity/apps") {
                    header(HttpHeaders.Authorization, "Bearer $oauthToken")
                }
            assertEquals(HttpStatusCode.Unauthorized, oauthBearerList.status)

            val oauthRevoke =
                client.post("/api/v1/identity/apps/revoke") {
                    header(HttpHeaders.Authorization, "Bearer $oauthToken")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"clientId":"$APP_A"}""")
                }
            assertEquals(HttpStatusCode.Unauthorized, oauthRevoke.status)

            val oauthRevokeAll =
                client.post("/api/v1/identity/apps/revoke-all") {
                    header(HttpHeaders.Authorization, "Bearer $oauthToken")
                }
            assertEquals(HttpStatusCode.Unauthorized, oauthRevokeAll.status)

            // Blank clientId -> 400.
            val blank =
                client.post("/api/v1/identity/apps/revoke") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("""{"clientId":"   "}""")
                }
            assertEquals(HttpStatusCode.BadRequest, blank.status)

            // Malformed JSON -> 400.
            val malformed =
                client.post("/api/v1/identity/apps/revoke") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    setBody("{not-json")
                }
            assertEquals(HttpStatusCode.BadRequest, malformed.status)
        }

    @Test
    fun `returns 501 when OAuth authorization service is unavailable`() =
        testApplication {
            val env = configureAuthV1TestApp()
            val accounts = env.accountRepository
            val tokens = env.tokenService
            val (_, token) = createOwner(env, "carol")

            application {
                routing {
                    route("/unavailable") {
                        connectedAppsRoutes(accounts, tokens, oauthAuthorizationService = null)
                    }
                }
            }

            val list =
                client.get("/unavailable/apps") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            assertEquals(HttpStatusCode.NotImplemented, list.status)
        }

    @Test
    fun `invalid logo_uri degrades to null on connected apps response`() =
        testApplication {
            val env = configureWithClients(logos = mapOf(APP_A to "javascript:alert(1)", APP_B to "http://beta.example.com/logo.png"))
            val (account, bearerToken) = createOwner(env, "dana")
            val did = requireNotNull(account.did)
            val handle = requireNotNull(account.handle)

            issueGrant(env, APP_A, did, handle, "atproto")
            issueGrant(env, APP_B, did, handle, "atproto")

            val listResponse =
                client.get("/api/v1/identity/apps") {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                }
            assertEquals(HttpStatusCode.OK, listResponse.status)
            val listed = json.decodeFromString<ConnectedAppsResponse>(listResponse.bodyAsText())
            assertEquals(2, listed.data.size)
            assertNull(assertNotNull(listed.data.find { it.clientId == APP_A }).clientLogoUri)
            assertNull(assertNotNull(listed.data.find { it.clientId == APP_B }).clientLogoUri)
        }

    private fun io.ktor.server.testing.TestApplicationBuilder.configureWithClients(
        logos: Map<String, String> = mapOf(APP_A to APP_A_LOGO),
    ): AuthV1TestEnvironment {
        val names = mapOf(APP_A to "Alpha Reader", APP_B to "Beta Writer")
        val resolver =
            OAuthClientMetadataResolver(
                httpClient =
                    HttpClient(
                        MockEngine { request ->
                            val id = request.url.toString()
                            val name = names[id] ?: "Unknown"
                            val body =
                                clientMetadataJson(
                                    clientId = id,
                                    redirectUri = "${id.substringBeforeLast('/')}/callback",
                                    scope = "atproto transition:generic",
                                    logoUri = logos[id],
                                ).replace("\"Journal Viewer\"", json.encodeToJsonElement(name).toString())
                            respond(
                                content = body,
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )
                        },
                    ),
            )
        return configureAuthV1TestApp(oauthClientMetadataResolver = resolver)
    }

    private fun createOwner(
        env: AuthV1TestEnvironment,
        username: String,
    ): Pair<Account, String> =
        runBlocking {
            val saved =
                env.accountRepository.save(
                    Account(id = Uuid.random(), username = username, displayName = username, createdAt = Clock.System.now()),
                )
            val ensured = env.atprotoIdentityService.ensureIdentity(saved)
            ensured to env.tokenService.generateAccessToken(ensured.id.toString())
        }

    private class IssuedGrant(
        val clientId: String,
        val refreshToken: String,
        val dpopKey: KeyPair,
        val nonce: String?,
    )

    private suspend fun ApplicationTestBuilder.issueGrant(
        env: AuthV1TestEnvironment,
        clientId: String,
        did: String,
        handle: String,
        scope: String,
    ): IssuedGrant {
        val redirectUri = "${clientId.substringBeforeLast('/')}/callback"
        val verifier = "verifier-${Uuid.random()}"
        val challenge =
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
            )
        val dpopKey = generateP256KeyPair()
        val par =
            env.oauthAuthorizationService.createPushedAuthorizationRequest(
                clientId = clientId,
                redirectUri = redirectUri,
                scope = scope,
                responseType = "code",
                codeChallenge = challenge,
                codeChallengeMethod = "S256",
                state = "state-1",
                loginHint = null,
                dpopProof = createDpopProof(dpopKey, "POST", "https://logdate.app/oauth/par"),
                htu = "https://logdate.app/oauth/par",
            )
        val redirect =
            Url(
                env.oauthAuthorizationService.completeAuthorization(
                    requestUri = par.requestUri,
                    subjectDid = did,
                    subjectHandle = handle,
                    approved = true,
                ),
            )
        val code = assertNotNull(redirect.parameters["code"])
        val tokenResponse =
            env.oauthAuthorizationService.exchangeAuthorizationCode(
                code = code,
                redirectUri = redirectUri,
                clientId = clientId,
                codeVerifier = verifier,
                dpopProof = createDpopProof(dpopKey, "POST", "https://logdate.app/oauth/token", nonce = par.dpopNonce),
                htu = "https://logdate.app/oauth/token",
            )
        return IssuedGrant(clientId, assertNotNull(tokenResponse.refresh_token), dpopKey, env.oauthNonceService.currentNonce())
    }

    private suspend fun ApplicationTestBuilder.refresh(grant: IssuedGrant) =
        client.post("/oauth/token") {
            header("DPoP", createDpopProof(grant.dpopKey, "POST", "https://logdate.app/oauth/token", nonce = grant.nonce))
            setBody(
                FormDataContent(
                    Parameters.build {
                        append("grant_type", "refresh_token")
                        append("refresh_token", grant.refreshToken)
                        append("client_id", grant.clientId)
                    },
                ),
            )
        }

    private companion object {
        const val APP_A = "https://alpha.example.com/client.json"
        const val APP_A_LOGO = "https://alpha.example.com/logo.png"
        const val APP_B = "https://beta.example.com/client.json"
    }
}
