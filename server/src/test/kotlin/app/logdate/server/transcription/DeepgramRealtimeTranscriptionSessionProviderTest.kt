package app.logdate.server.transcription

import app.logdate.shared.model.transcription.CloudAudioInputFormat
import app.logdate.shared.model.transcription.CloudTranscriptionMode
import app.logdate.shared.model.transcription.CloudTranscriptionSessionRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DeepgramRealtimeTranscriptionSessionProviderTest {
    @Test
    fun `reserve session mints short lived Deepgram Nova-3 lease`() =
        runTest {
            lateinit var capturedRequest: HttpRequestData
            val provider =
                DeepgramRealtimeTranscriptionSessionProvider(
                    apiKey = "dg-server-key",
                    httpClient =
                        HttpClient(
                            MockEngine { request ->
                                capturedRequest = request
                                respond(
                                    content = """{"access_token":"ephemeral-dg-token","expires_in":60}""",
                                    status = HttpStatusCode.OK,
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            },
                        ),
                    nowEpochSeconds = { 1_800_000_000L },
                )

            val lease =
                provider.reserveSession(
                    accountId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
                    request =
                        CloudTranscriptionSessionRequest(
                            noteId = "note-42",
                            language = "en-US",
                            mode = CloudTranscriptionMode.REALTIME,
                        ),
                    sessionId = "session-42",
                )

            assertEquals("https://api.deepgram.com/v1/auth/grant", capturedRequest.url.toString())
            assertEquals("Token dg-server-key", capturedRequest.headers[HttpHeaders.Authorization])
            assertTrue((capturedRequest.body as TextContent).text.contains("\"ttl_seconds\":60"))
            assertEquals("session-42", lease.sessionId)
            assertEquals(CloudAudioInputFormat.PCM16_MONO_16KHZ, lease.inputFormat)
            assertEquals("ephemeral-dg-token", lease.clientSecretValue)
            assertEquals(1_800_000_060L, lease.clientSecretExpiresAtEpochSeconds)
            assertEquals("nova-3", lease.modelId)
            assertTrue(lease.realtimeUrl.orEmpty().startsWith("wss://api.deepgram.com/v1/listen?model=nova-3"))
            assertTrue(lease.realtimeUrl.orEmpty().contains("sample_rate=16000"))
            assertTrue(lease.realtimeUrl.orEmpty().contains("language=en-US"))
        }

    @Test
    fun `reserve session fails closed when Deepgram rejects grant`() =
        runTest {
            val provider =
                DeepgramRealtimeTranscriptionSessionProvider(
                    apiKey = "dg-bad-key",
                    httpClient =
                        HttpClient(
                            MockEngine {
                                respond(
                                    content = """{"err_code":"INVALID_AUTH"}""",
                                    status = HttpStatusCode.Unauthorized,
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            },
                        ),
                )

            assertFailsWith<CloudTranscriptionSessionUnavailableException> {
                provider.reserveSession(
                    accountId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
                    request = CloudTranscriptionSessionRequest(noteId = "note-42"),
                    sessionId = "session-42",
                )
            }
        }
}
