package app.logdate.server.transcription

import app.logdate.shared.model.transcription.CloudAudioInputFormat
import app.logdate.shared.model.transcription.CloudTranscriptionSessionRequest
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Provider that mints short-lived Deepgram auth tokens for Nova-3 realtime
 * streaming transcription (`PCM16_MONO_16KHZ`).
 */
class DeepgramRealtimeTranscriptionSessionProvider(
    private val apiKey: String,
    private val httpClient: HttpClient,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    private val modelId: String = DEFAULT_MODEL,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1_000L },
) : CloudTranscriptionSessionProvider {
    override suspend fun reserveSession(
        accountId: UUID,
        request: CloudTranscriptionSessionRequest,
        sessionId: String,
    ): CloudTranscriptionSessionLease {
        val response =
            runCatching {
                httpClient.post(DEEPGRAM_GRANT_URL) {
                    header(HttpHeaders.Authorization, "Token $apiKey")
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(DeepgramGrantRequest(ttlSeconds = GRANT_TTL_SECONDS)))
                }
            }.getOrElse { error ->
                Napier.w("Failed to mint Deepgram realtime transcription token", error)
                throw CloudTranscriptionSessionUnavailableException("Realtime transcription provider unavailable", error)
            }

        val body = response.bodyAsText()
        if (!response.status.isSuccess()) {
            Napier.w("Deepgram token grant failed: ${response.status}")
            throw CloudTranscriptionSessionUnavailableException("Realtime transcription provider rejected session setup")
        }

        val granted =
            runCatching { json.decodeFromString<DeepgramGrantResponse>(body) }
                .getOrElse { error ->
                    Napier.w("Deepgram token grant response could not be decoded", error)
                    throw CloudTranscriptionSessionUnavailableException("Realtime transcription provider returned invalid setup")
                }
        val token =
            granted.accessToken
                .takeIf { it.isNotBlank() }
                ?: throw CloudTranscriptionSessionUnavailableException("Realtime transcription provider returned no client secret")

        val encodedLanguage = request.language.encodeURLQueryComponent()
        val encodedModel = modelId.encodeURLQueryComponent()
        val realtimeUrl =
            "wss://api.deepgram.com/v1/listen" +
                "?model=$encodedModel" +
                "&encoding=linear16" +
                "&sample_rate=16000" +
                "&channels=1" +
                "&interim_results=true" +
                "&punctuate=true" +
                "&smart_format=true" +
                "&endpointing=300" +
                "&utterance_end_ms=1000" +
                "&language=$encodedLanguage"

        return CloudTranscriptionSessionLease(
            sessionId = sessionId,
            streamPath = "/api/v1/transcription/sessions/$sessionId/stream",
            inputFormat = CloudAudioInputFormat.PCM16_MONO_16KHZ,
            realtimeUrl = realtimeUrl,
            clientSecretValue = token,
            clientSecretExpiresAtEpochSeconds = nowEpochSeconds() + granted.expiresIn,
            modelId = modelId,
        )
    }

    private companion object {
        const val DEFAULT_MODEL = "nova-3"
        const val GRANT_TTL_SECONDS = 60
        const val DEEPGRAM_GRANT_URL = "https://api.deepgram.com/v1/auth/grant"
    }
}

@Serializable
private data class DeepgramGrantRequest(
    @SerialName("ttl_seconds")
    val ttlSeconds: Int,
)

@Serializable
private data class DeepgramGrantResponse(
    @SerialName("access_token")
    val accessToken: String = "",
    @SerialName("expires_in")
    val expiresIn: Long = 60L,
)
