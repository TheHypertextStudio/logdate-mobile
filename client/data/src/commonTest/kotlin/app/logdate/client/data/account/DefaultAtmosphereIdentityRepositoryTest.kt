package app.logdate.client.data.account

import app.logdate.client.datastore.SessionStorage
import app.logdate.client.datastore.UserSession
import app.logdate.client.networking.AtmosphereIdentityApiClient
import app.logdate.client.repository.account.AppPasswordCreateResult
import app.logdate.client.repository.account.AppPasswordReviewResult
import app.logdate.client.repository.account.AppPasswordsResult
import app.logdate.client.repository.account.ConnectedAppsResult
import app.logdate.client.repository.account.CreatedAppPassword
import app.logdate.client.repository.account.PublicationConfirmResult
import app.logdate.client.repository.account.PublicationReviewResult
import app.logdate.client.repository.account.PublicationState
import app.logdate.client.repository.account.PublicationStatusResult
import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationResponse
import app.logdate.shared.model.ServerDescriptor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DefaultAtmosphereIdentityRepositoryTest {
    private val credential =
        PasskeyAuthenticationResponse(
            id = "cred-1",
            rawId = "cred-1",
            response =
                AuthenticatorAssertionResponse(
                    clientDataJSON = "client-data",
                    authenticatorData = "auth-data",
                    signature = "sig-data",
                    userHandle = "alice",
                ),
        )

    private fun repository(
        session: UserSession? = UserSession(accessToken = "tk-owner", refreshToken = "rf-owner", accountId = "acc-1"),
        engine: MockEngine,
    ): DefaultAtmosphereIdentityRepository {
        val client = AtmosphereIdentityApiClient(HttpClient(engine), FakeAtmosphereConfigRepository())
        return DefaultAtmosphereIdentityRepository(client, AtmosphereFakeSessionStorage(session))
    }

    @Test
    fun `publication status maps 200 to typed state and 501 or 409 to unavailable`() =
        runTest {
            val okRepo =
                repository(
                    engine =
                        MockEngine { request ->
                            assertEquals("/api/v1/identity/publication", request.url.encodedPath)
                            assertEquals("Bearer tk-owner", request.headers[HttpHeaders.Authorization])
                            respond(
                                content = """{"username":"alice.logdate.app","state":"private"}""",
                                status = HttpStatusCode.OK,
                                headers = jsonHeaders(),
                            )
                        },
                )
            val ok = assertIs<PublicationStatusResult.Available>(okRepo.getPublicationStatus().getOrThrow())
            assertEquals("alice.logdate.app", ok.status.username)
            assertEquals(PublicationState.PRIVATE, ok.status.state)

            for (status in listOf(HttpStatusCode.NotImplemented, HttpStatusCode.Conflict)) {
                val repo =
                    repository(
                        engine = MockEngine { respond("""{"error":{"code":"PUBLICATION_UNAVAILABLE"}}""", status, jsonHeaders()) },
                    )
                assertEquals(PublicationStatusResult.Unavailable, repo.getPublicationStatus().getOrThrow())
            }
        }

    @Test
    fun `publication review and confirm cover 200 202 403 and 409`() =
        runTest {
            val reviewRepo =
                repository(
                    engine =
                        MockEngine { request ->
                            assertEquals(HttpMethod.Post, request.method)
                            assertEquals("/api/v1/identity/publication/review", request.url.encodedPath)
                            respond(
                                content =
                                    """
                                    {
                                      "reviewId": "rev-1",
                                      "username": "alice.logdate.app",
                                      "history": {"updates": 2, "signingChanges": 1, "recoveryChanges": 0, "previousUsernames": ["alice0.logdate.app"]},
                                      "passkey": {"challenge": "ch-1", "rpId": "logdate.app", "allowCredentials": []}
                                    }
                                    """.trimIndent(),
                                status = HttpStatusCode.OK,
                                headers = jsonHeaders(),
                            )
                        },
                )
            val ready = assertIs<PublicationReviewResult.Ready>(reviewRepo.beginPublicationReview().getOrThrow())
            assertEquals("rev-1", ready.prompt.reviewId)
            assertEquals(2, ready.prompt.history.updates)
            assertEquals(listOf("alice0.logdate.app"), ready.prompt.history.previousUsernames)

            val acceptedRepo =
                repository(
                    engine =
                        MockEngine { request ->
                            assertEquals(HttpMethod.Post, request.method)
                            assertEquals("/api/v1/identity/publication/confirm", request.url.encodedPath)
                            respond("""{"state":"pending"}""", HttpStatusCode.Accepted, jsonHeaders())
                        },
                )
            assertEquals(
                PublicationConfirmResult.Pending,
                acceptedRepo.confirmPublication("rev-1", "ch-1", credential).getOrThrow(),
            )

            val failedRepo =
                repository(
                    engine =
                        MockEngine {
                            respond(
                                """{"error":{"code":"PUBLICATION_CONFIRMATION_FAILED"}}""",
                                HttpStatusCode.Forbidden,
                                jsonHeaders(),
                            )
                        },
                )
            assertEquals(
                PublicationConfirmResult.ConfirmationFailed,
                failedRepo.confirmPublication("rev-1", "ch-1", credential).getOrThrow(),
            )

            val conflictRepo =
                repository(
                    engine =
                        MockEngine {
                            respond(
                                """{"error":{"code":"PUBLICATION_UNAVAILABLE"}}""",
                                HttpStatusCode.Conflict,
                                jsonHeaders(),
                            )
                        },
                )
            assertEquals(
                PublicationConfirmResult.Unavailable,
                conflictRepo.confirmPublication("rev-1", "ch-1", credential).getOrThrow(),
            )
        }

    @Test
    fun `connected apps list revoke and revoke all handle 200 and 501`() =
        runTest {
            val listRepo =
                repository(
                    engine =
                        MockEngine { request ->
                            when (request.url.encodedPath) {
                                "/api/v1/identity/apps" -> {
                                    respond(
                                        content =
                                            """
                                            {
                                              "success": true,
                                              "data": [{
                                                "clientId": "https://bsky.app/client-metadata.json",
                                                "clientName": "Bluesky Web",
                                                "scope": "atproto transition:generic",
                                                "grantedAt": "2026-12-01T10:00:00Z",
                                                "expiresAt": "2027-01-01T10:00:00Z",
                                                "sessionCount": 2
                                              }]
                                            }
                                            """.trimIndent(),
                                        status = HttpStatusCode.OK,
                                        headers = jsonHeaders(),
                                    )
                                }

                                "/api/v1/identity/apps/revoke" -> {
                                    respond(
                                        """{"success":true,"data":{"clientId":"https://bsky.app/client-metadata.json","revokedCount":2}}""",
                                        HttpStatusCode.OK,
                                        jsonHeaders(),
                                    )
                                }

                                "/api/v1/identity/apps/revoke-all" -> {
                                    respond(
                                        """{"success":true,"data":{"revokedCount":3}}""",
                                        HttpStatusCode.OK,
                                        jsonHeaders(),
                                    )
                                }

                                else -> {
                                    error("Unexpected path ${request.url.encodedPath}")
                                }
                            }
                        },
                )
            val apps = assertIs<ConnectedAppsResult.Available>(listRepo.listConnectedApps().getOrThrow())
            assertEquals(1, apps.apps.size)
            assertEquals("Bluesky Web", apps.apps.single().clientName)
            assertEquals(2, apps.apps.single().sessionCount)
            assertEquals(2, listRepo.revokeConnectedApp("https://bsky.app/client-metadata.json").getOrThrow().revokedCount)
            assertEquals(3, listRepo.revokeAllConnectedApps().getOrThrow().revokedCount)

            val disabledRepo =
                repository(
                    engine =
                        MockEngine {
                            respond(
                                """{"error":{"code":"CONNECTED_APPS_UNAVAILABLE"}}""",
                                HttpStatusCode.NotImplemented,
                                jsonHeaders(),
                            )
                        },
                )
            assertEquals(ConnectedAppsResult.Unavailable, disabledRepo.listConnectedApps().getOrThrow())
        }

    @Test
    fun `app passwords handle 200 201 204 409 and redact secret in toString`() =
        runTest {
            val repo =
                repository(
                    engine =
                        MockEngine { request ->
                            when {
                                request.method == HttpMethod.Get && request.url.encodedPath == "/api/v1/identity/app-passwords" -> {
                                    respond(
                                        """{"passwords":[{"id":"pw-1","name":"Laptop reader","createdAt":"2026-12-10T12:00:00Z"}]}""",
                                        HttpStatusCode.OK,
                                        jsonHeaders(),
                                    )
                                }

                                request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/identity/app-passwords/review" -> {
                                    respond(
                                        """{"challenge":"ch-pw","rpId":"logdate.app","allowCredentials":[]}""",
                                        HttpStatusCode.OK,
                                        jsonHeaders(),
                                    )
                                }

                                request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/identity/app-passwords" -> {
                                    respond(
                                        """{"password":"super-secret-value-1234"}""",
                                        HttpStatusCode.Created,
                                        jsonHeaders(),
                                    )
                                }

                                request.method == HttpMethod.Delete && request.url.encodedPath == "/api/v1/identity/app-passwords/pw-1" -> {
                                    respond("", HttpStatusCode.NoContent)
                                }

                                else -> {
                                    error("Unexpected request ${request.method} ${request.url.encodedPath}")
                                }
                            }
                        },
                )
            val listed = assertIs<AppPasswordsResult.Available>(repo.listAppPasswords().getOrThrow())
            assertEquals("Laptop reader", listed.passwords.single().name)
            val review = assertIs<AppPasswordReviewResult.Ready>(repo.beginAppPasswordReview("Laptop reader").getOrThrow())
            assertEquals("ch-pw", review.options.challenge)
            val created =
                assertIs<AppPasswordCreateResult.Created>(repo.createAppPassword("Laptop reader", "ch-pw", credential).getOrThrow())
            assertEquals("super-secret-value-1234", created.secret.password)
            assertFalse(created.secret.toString().contains("super-secret-value-1234"))
            assertFalse(CreatedAppPassword("abcd-efgh").toString().contains("abcd-efgh"))
            assertTrue(repo.revokeAppPassword("pw-1").isSuccess)

            val unavailableRepo =
                repository(
                    engine =
                        MockEngine {
                            respond(
                                """{"error":{"code":"APP_PASSWORD_UNAVAILABLE"}}""",
                                HttpStatusCode.Conflict,
                                jsonHeaders(),
                            )
                        },
                )
            assertEquals(AppPasswordsResult.Unavailable, unavailableRepo.listAppPasswords().getOrThrow())
            assertEquals(AppPasswordReviewResult.Unavailable, unavailableRepo.beginAppPasswordReview("Test").getOrThrow())
            assertEquals(
                AppPasswordCreateResult.Unavailable,
                unavailableRepo.createAppPassword("Test", "ch-pw", credential).getOrThrow(),
            )
        }

    @Test
    fun `missing session fails cleanly without issuing request`() =
        runTest {
            var called = false
            val repo =
                repository(
                    session = null,
                    engine =
                        MockEngine {
                            called = true
                            respond("", HttpStatusCode.OK)
                        },
                )
            assertTrue(repo.getPublicationStatus().isFailure)
            assertFalse(called)
        }

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
}

private class AtmosphereFakeSessionStorage(
    session: UserSession?,
) : SessionStorage {
    private val sessions = MutableStateFlow(session)

    override fun getSession(): UserSession? = sessions.value

    override fun getSessionFlow(): Flow<UserSession?> = sessions

    override suspend fun hasValidSession(): Boolean = sessions.value != null

    override suspend fun saveSession(session: UserSession) {
        sessions.value = session
    }

    override suspend fun clearSession() {
        sessions.value = null
    }
}

private class FakeAtmosphereConfigRepository : LogDateConfigRepository {
    private val backend = MutableStateFlow("http://localhost")
    private val version = MutableStateFlow("v1")
    private val base = MutableStateFlow("http://localhost/api/v1")
    private val local = MutableStateFlow("localhost:8765")
    private val descriptor = MutableStateFlow<ServerDescriptor?>(null)

    override val backendUrl: StateFlow<String> = backend
    override val apiVersion: StateFlow<String> = version
    override val apiBaseUrl: Flow<String> = base
    override val localServerAddress: StateFlow<String> = local
    override val serverDescriptor: StateFlow<ServerDescriptor?> = descriptor

    override suspend fun updateBackendUrl(url: String) = Unit

    override suspend fun updateApiVersion(version: String) = Unit

    override suspend fun updateLocalServerAddress(address: String) = Unit

    override suspend fun updateServerDescriptor(descriptor: ServerDescriptor?) = Unit

    override suspend fun resetToDefaults() = Unit

    override fun getCurrentBackendUrl(): String = backend.value

    override fun getCurrentApiBaseUrl(): String = base.value

    override fun getCurrentServerDescriptor(): ServerDescriptor? = descriptor.value
}
