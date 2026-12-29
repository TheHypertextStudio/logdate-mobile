package app.logdate.client.networking

import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlueskyMigrationApiClientTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun createClient(mockEngine: MockEngine): BlueskyMigrationApiClient {
        val httpClient =
            HttpClient(mockEngine) {
                install(ContentNegotiation) { json(json) }
            }
        return BlueskyMigrationApiClient(httpClient, TestConfigRepository(), json)
    }

    @Test
    fun `getStatus calls status endpoint with bearer auth`() =
        runTest {
            var capturedPath = ""
            var capturedAuth = ""
            val client =
                createClient(
                    MockEngine { request ->
                        capturedPath = request.url.encodedPath
                        capturedAuth = request.headers[HttpHeaders.Authorization].orEmpty()
                        assertEquals(HttpMethod.Get, request.method)
                        respond(
                            content =
                                """
                                {
                                  "success": true,
                                  "data": {
                                    "migrationId": "mig-1",
                                    "did": "did:plc:alice123",
                                    "handle": "alice.bsky.social",
                                    "sourcePdsUrl": "https://bsky.social",
                                    "mode": "identity_only",
                                    "phase": "awaiting_confirmation",
                                    "estimatedRepoBytes": 1024,
                                    "blobCount": 2,
                                    "importedRecords": 0,
                                    "importedBlobs": 0,
                                    "reservedSigningKey": "did:key:zReserved",
                                    "updatedAt": "2026-12-29T12:00:00Z"
                                  }
                                }
                                """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )

            val result = client.getStatus("tok-123")

            assertTrue(result.isSuccess)
            assertEquals("/api/v1/identity/migration/status", capturedPath)
            assertEquals("Bearer tok-123", capturedAuth)
            assertEquals(BlueskyMigrationPhaseDto.AWAITING_CONFIRMATION, result.getOrThrow().phase)
            assertEquals("mig-1", result.getOrThrow().migrationId)
        }

    @Test
    fun `getStatus with migrationId calls id endpoint`() =
        runTest {
            var capturedPath = ""
            val client =
                createClient(
                    MockEngine { request ->
                        capturedPath = request.url.encodedPath
                        respond(
                            content = """{"error":{"code":"MIGRATION_NOT_FOUND","message":"Not found"}}""",
                            status = HttpStatusCode.NotFound,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )

            val result = client.getStatus("tok-123", "mig-42")

            assertTrue(result.isFailure)
            assertEquals("/api/v1/identity/migration/mig-42", capturedPath)
            val error = result.exceptionOrNull() as BlueskyMigrationApiException
            assertEquals(404, error.httpStatus)
            assertEquals("MIGRATION_NOT_FOUND", error.errorCode)
        }

    @Test
    fun `inspect posts request and parses response`() =
        runTest {
            var capturedPath = ""
            val client =
                createClient(
                    MockEngine { request ->
                        capturedPath = request.url.encodedPath
                        assertEquals(HttpMethod.Post, request.method)
                        respond(
                            content =
                                """
                                {
                                  "success": true,
                                  "data": {
                                    "migrationId": "mig-1",
                                    "did": "did:plc:alice123",
                                    "handle": "alice.bsky.social",
                                    "sourcePdsUrl": "https://bsky.social",
                                    "recommendedMode": "identity_only",
                                    "maxRepoBytes": 52428800,
                                    "estimatedRepoBytes": 12582912,
                                    "blobCount": 14,
                                    "repoActive": true,
                                    "repoRev": "rev1",
                                    "currentRotationKeys": ["did:key:zOld"],
                                    "currentPdsEndpoint": "https://pds.example.com",
                                    "phase": "inspected"
                                  }
                                }
                                """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )

            val result =
                client.inspect(
                    accessToken = "tok-123",
                    request =
                        BlueskyMigrationInspectRequestDto(
                            handle = "alice.bsky.social",
                            sourcePdsUrl = null,
                            identifier = "alice.bsky.social",
                            password = "app-password-secret",
                        ),
                )

            assertTrue(result.isSuccess)
            assertEquals("/api/v1/identity/migration/inspect", capturedPath)
            assertEquals(52_428_800L, result.getOrThrow().maxRepoBytes)
            assertEquals(14, result.getOrThrow().blobCount)
        }

    @Test
    fun `stage posts selected mode and parses passkey options`() =
        runTest {
            val client =
                createClient(
                    MockEngine { request ->
                        assertEquals("/api/v1/identity/migration/stage", request.url.encodedPath)
                        respond(
                            content =
                                """
                                {
                                  "success": true,
                                  "data": {
                                    "migrationId": "mig-1",
                                    "did": "did:plc:alice123",
                                    "handle": "alice.bsky.social",
                                    "mode": "identity_only",
                                    "phase": "awaiting_confirmation",
                                    "reservedSigningKey": "did:key:zReserved",
                                    "importedRecords": 0,
                                    "importedBlobs": 0,
                                    "plcTokenRequested": true,
                                    "plannedCredentials": {
                                      "rotationKeys": ["did:key:zRecovery", "did:key:zServer"],
                                      "alsoKnownAs": ["at://alice.bsky.social"],
                                      "verificationMethods": {"atproto": "did:key:zReserved"},
                                      "services": {
                                        "atproto_pds": {
                                          "type": "AtprotoPersonalDataServer",
                                          "endpoint": "https://cloud.logdate.app"
                                        }
                                      }
                                    },
                                    "passkey": {
                                      "challenge": "chal-1",
                                      "rpId": "cloud.logdate.app",
                                      "allowCredentials": ["cred-1"],
                                      "timeout": 300000
                                    }
                                  }
                                }
                                """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )

            val result =
                client.stage(
                    accessToken = "tok-123",
                    request = BlueskyMigrationStageRequestDto(migrationId = "mig-1", mode = BlueskyMigrationModeDto.IDENTITY_ONLY),
                )

            assertTrue(result.isSuccess)
            val data = result.getOrThrow()
            assertEquals("did:key:zRecovery", data.plannedCredentials.rotationKeys.first())
            assertEquals("chal-1", data.passkey.challenge)
        }

    @Test
    fun `complete posts plc token and passkey response`() =
        runTest {
            val client =
                createClient(
                    MockEngine { request ->
                        assertEquals("/api/v1/identity/migration/complete", request.url.encodedPath)
                        respond(
                            content =
                                """
                                {
                                  "success": true,
                                  "data": {
                                    "migrationId": "mig-1",
                                    "did": "did:plc:alice123",
                                    "handle": "alice.bsky.social",
                                    "mode": "full_repo",
                                    "phase": "complete",
                                    "logdatePdsActivated": true,
                                    "sourceDeactivated": false,
                                    "sourceDeactivationNote": "Source PDS was temporarily unreachable after cutover.",
                                    "rotationKeys": ["did:key:zRecovery"],
                                    "importedRecords": 120,
                                    "importedBlobs": 8
                                  }
                                }
                                """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )

            val result =
                client.complete(
                    accessToken = "tok-123",
                    request =
                        BlueskyMigrationCompleteRequestDto(
                            migrationId = "mig-1",
                            plcToken = "12345-67890",
                            challenge = "chal-1",
                            credential =
                                PasskeyAuthenticationResponse(
                                    id = "cred-1",
                                    rawId = "cred-1",
                                    response =
                                        AuthenticatorAssertionResponse(
                                            clientDataJSON = "cdj",
                                            authenticatorData = "ad",
                                            signature = "sig",
                                            userHandle = null,
                                        ),
                                ),
                        ),
                )

            assertTrue(result.isSuccess)
            val data = result.getOrThrow()
            assertTrue(data.logdatePdsActivated)
            assertFalse(data.sourceDeactivated)
            assertEquals("Source PDS was temporarily unreachable after cutover.", data.sourceDeactivationNote)
            assertEquals(120, data.importedRecords)
        }

    @Test
    fun `request DTOs redact secrets in toString`() {
        val inspect =
            BlueskyMigrationInspectRequestDto(
                handle = "alice.bsky.social",
                identifier = "alice.bsky.social",
                password = "super-secret-password",
            )
        val complete =
            BlueskyMigrationCompleteRequestDto(
                migrationId = "mig-1",
                plcToken = "secret-plc-token",
                challenge = "secret-challenge",
                credential =
                    PasskeyAuthenticationResponse(
                        id = "cred-1",
                        rawId = "cred-1",
                        response = AuthenticatorAssertionResponse("c", "a", "s", null),
                    ),
            )

        assertFalse(inspect.toString().contains("super-secret-password"))
        assertTrue(inspect.toString().contains("[REDACTED]"))
        assertFalse(complete.toString().contains("secret-plc-token"))
        assertFalse(complete.toString().contains("secret-challenge"))
        assertTrue(complete.toString().contains("[REDACTED]"))
    }

    @Test
    fun `maps 501 unavailable and non-json errors safely`() =
        runTest {
            val unavailableClient =
                createClient(
                    MockEngine {
                        respond(
                            content = """{"error":{"code":"MIGRATION_UNAVAILABLE","message":"Disabled"}}""",
                            status = HttpStatusCode.NotImplemented,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            val unavailable = unavailableClient.getStatus("tok").exceptionOrNull() as BlueskyMigrationApiException
            assertEquals(501, unavailable.httpStatus)
            assertEquals("MIGRATION_UNAVAILABLE", unavailable.errorCode)

            val plainTextClient =
                createClient(
                    MockEngine {
                        respond(
                            content = "Bad Gateway",
                            status = HttpStatusCode.BadGateway,
                        )
                    },
                )
            val plain = plainTextClient.getStatus("tok").exceptionOrNull() as BlueskyMigrationApiException
            assertEquals(502, plain.httpStatus)
            assertEquals("HTTP_502", plain.errorCode)
        }
}
