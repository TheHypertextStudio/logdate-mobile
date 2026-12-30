package app.logdate.client.networking

import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Client for owner-only Atmosphere identity (`did:plc` publication), connected third-party OAuth
 * apps, and app password management endpoints under `/api/v1/identity/`.
 */
interface AtmosphereIdentityApiClientContract {
    suspend fun getPublicationStatus(accessToken: String): Result<AtmosphereHttpOutcome<PlcPublicationStatusDto>>

    suspend fun beginPublicationReview(accessToken: String): Result<AtmosphereHttpOutcome<PlcPublicationReviewDto>>

    suspend fun confirmPublication(
        accessToken: String,
        request: PlcPublicationConfirmRequestDto,
    ): Result<AtmosphereConfirmOutcome>

    suspend fun listConnectedApps(accessToken: String): Result<AtmosphereHttpOutcome<List<ConnectedAppDto>>>

    suspend fun revokeConnectedApp(
        accessToken: String,
        clientId: String,
    ): Result<RevokeConnectedAppDataDto>

    suspend fun revokeAllConnectedApps(accessToken: String): Result<RevokeAllConnectedAppsDataDto>

    suspend fun listAppPasswords(accessToken: String): Result<AtmosphereHttpOutcome<List<AppPasswordSummaryDto>>>

    suspend fun beginAppPasswordReview(
        accessToken: String,
        name: String,
    ): Result<AtmosphereHttpOutcome<PasskeyAuthenticationOptions>>

    suspend fun createAppPassword(
        accessToken: String,
        request: AppPasswordCreateRequestDto,
    ): Result<AtmosphereHttpOutcome<AppPasswordSecretDto>>

    suspend fun revokeAppPassword(
        accessToken: String,
        id: String,
    ): Result<Unit>
}

sealed interface AtmosphereHttpOutcome<out T> {
    data class Available<T>(
        val value: T,
    ) : AtmosphereHttpOutcome<T>

    data object Unavailable : AtmosphereHttpOutcome<Nothing>
}

sealed interface AtmosphereConfirmOutcome {
    data object Pending : AtmosphereConfirmOutcome

    data object ConfirmationFailed : AtmosphereConfirmOutcome

    data object Unavailable : AtmosphereConfirmOutcome
}

class AtmosphereIdentityApiClient(
    private val httpClient: HttpClient,
    private val configRepository: LogDateConfigRepository,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
) : AtmosphereIdentityApiClientContract {
    private suspend fun baseUrl(): String = configRepository.apiBaseUrl.first()

    override suspend fun getPublicationStatus(accessToken: String): Result<AtmosphereHttpOutcome<PlcPublicationStatusDto>> =
        runOutcome(
            failureMessage = "Failed to load identity publication status",
            request = {
                httpClient.get("${baseUrl()}/identity/publication") {
                    header("Authorization", "Bearer $accessToken")
                }
            },
            decode = { body -> json.decodeFromString<PlcPublicationStatusDto>(body) },
        )

    override suspend fun beginPublicationReview(accessToken: String): Result<AtmosphereHttpOutcome<PlcPublicationReviewDto>> =
        runOutcome(
            failureMessage = "Failed to start identity publication review",
            request = {
                httpClient.post("${baseUrl()}/identity/publication/review") {
                    header("Authorization", "Bearer $accessToken")
                }
            },
            decode = { body -> json.decodeFromString<PlcPublicationReviewDto>(body) },
        )

    override suspend fun confirmPublication(
        accessToken: String,
        request: PlcPublicationConfirmRequestDto,
    ): Result<AtmosphereConfirmOutcome> =
        try {
            val response =
                httpClient.post("${baseUrl()}/identity/publication/confirm") {
                    header("Authorization", "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(PlcPublicationConfirmRequestDto.serializer(), request))
                }
            when {
                response.status == HttpStatusCode.Accepted || response.status.isSuccess() -> {
                    Result.success(AtmosphereConfirmOutcome.Pending)
                }

                response.status == HttpStatusCode.Forbidden -> {
                    Result.success(AtmosphereConfirmOutcome.ConfirmationFailed)
                }

                response.status.isUnavailableStatus() -> {
                    Result.success(AtmosphereConfirmOutcome.Unavailable)
                }

                else -> {
                    Result.failure(parseError(response, "Failed to confirm identity publication"))
                }
            }
        } catch (error: Exception) {
            Napier.w("Failed to confirm identity publication", error)
            Result.failure(error)
        }

    override suspend fun listConnectedApps(accessToken: String): Result<AtmosphereHttpOutcome<List<ConnectedAppDto>>> =
        runOutcome(
            failureMessage = "Failed to load connected apps",
            request = {
                httpClient.get("${baseUrl()}/identity/apps") {
                    header("Authorization", "Bearer $accessToken")
                }
            },
            decode = { body -> json.decodeFromString<ConnectedAppsResponseDto>(body).data },
        )

    override suspend fun revokeConnectedApp(
        accessToken: String,
        clientId: String,
    ): Result<RevokeConnectedAppDataDto> =
        runRequired(
            failureMessage = "Failed to disconnect app",
            request = {
                httpClient.post("${baseUrl()}/identity/apps/revoke") {
                    header("Authorization", "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(RevokeConnectedAppRequestDto.serializer(), RevokeConnectedAppRequestDto(clientId)))
                }
            },
            decode = { body -> json.decodeFromString<RevokeConnectedAppResponseDto>(body).data },
        )

    override suspend fun revokeAllConnectedApps(accessToken: String): Result<RevokeAllConnectedAppsDataDto> =
        runRequired(
            failureMessage = "Failed to disconnect all apps",
            request = {
                httpClient.post("${baseUrl()}/identity/apps/revoke-all") {
                    header("Authorization", "Bearer $accessToken")
                }
            },
            decode = { body -> json.decodeFromString<RevokeAllConnectedAppsResponseDto>(body).data },
        )

    override suspend fun listAppPasswords(accessToken: String): Result<AtmosphereHttpOutcome<List<AppPasswordSummaryDto>>> =
        runOutcome(
            failureMessage = "Failed to load app passwords",
            request = {
                httpClient.get("${baseUrl()}/identity/app-passwords") {
                    header("Authorization", "Bearer $accessToken")
                }
            },
            decode = { body -> json.decodeFromString<AppPasswordListDto>(body).passwords },
        )

    override suspend fun beginAppPasswordReview(
        accessToken: String,
        name: String,
    ): Result<AtmosphereHttpOutcome<PasskeyAuthenticationOptions>> =
        runOutcome(
            failureMessage = "Failed to start app password review",
            request = {
                httpClient.post("${baseUrl()}/identity/app-passwords/review") {
                    header("Authorization", "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(AppPasswordReviewRequestDto.serializer(), AppPasswordReviewRequestDto(name)))
                }
            },
            decode = { body -> json.decodeFromString<PasskeyAuthenticationOptions>(body) },
        )

    override suspend fun createAppPassword(
        accessToken: String,
        request: AppPasswordCreateRequestDto,
    ): Result<AtmosphereHttpOutcome<AppPasswordSecretDto>> =
        try {
            val response =
                httpClient.post("${baseUrl()}/identity/app-passwords") {
                    header("Authorization", "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(AppPasswordCreateRequestDto.serializer(), request))
                }
            when {
                response.status.isSuccess() -> {
                    // Never log the response body: it contains a one-time app password secret.
                    val payload = json.decodeFromString<AppPasswordSecretDto>(response.bodyAsText())
                    Result.success(AtmosphereHttpOutcome.Available(payload))
                }

                response.status.isUnavailableStatus() -> {
                    Result.success(AtmosphereHttpOutcome.Unavailable)
                }

                else -> {
                    Result.failure(parseError(response, "Failed to create app password"))
                }
            }
        } catch (error: Exception) {
            Napier.w("Failed to create app password")
            Result.failure(error)
        }

    override suspend fun revokeAppPassword(
        accessToken: String,
        id: String,
    ): Result<Unit> =
        try {
            val response =
                httpClient.delete("${baseUrl()}/identity/app-passwords/${id.encodeURLPathPart()}") {
                    header("Authorization", "Bearer $accessToken")
                }
            if (response.status == HttpStatusCode.NoContent || response.status.isSuccess()) {
                Result.success(Unit)
            } else {
                Result.failure(parseError(response, "Failed to revoke app password"))
            }
        } catch (error: Exception) {
            Napier.w("Failed to revoke app password", error)
            Result.failure(error)
        }

    private suspend fun <T> runOutcome(
        failureMessage: String,
        request: suspend () -> HttpResponse,
        decode: (String) -> T,
    ): Result<AtmosphereHttpOutcome<T>> =
        try {
            val response = request()
            when {
                response.status.isSuccess() -> {
                    Result.success(AtmosphereHttpOutcome.Available(decode(response.bodyAsText())))
                }

                response.status.isUnavailableStatus() -> {
                    Result.success(AtmosphereHttpOutcome.Unavailable)
                }

                else -> {
                    Result.failure(parseError(response, failureMessage))
                }
            }
        } catch (error: Exception) {
            Napier.w(failureMessage, error)
            Result.failure(error)
        }

    private suspend fun <T> runRequired(
        failureMessage: String,
        request: suspend () -> HttpResponse,
        decode: (String) -> T,
    ): Result<T> =
        try {
            val response = request()
            if (response.status.isSuccess()) {
                Result.success(decode(response.bodyAsText()))
            } else {
                Result.failure(parseError(response, failureMessage))
            }
        } catch (error: Exception) {
            Napier.w(failureMessage, error)
            Result.failure(error)
        }

    private suspend fun parseError(
        response: HttpResponse,
        fallback: String,
    ): IdentityApiException {
        val body = response.bodyAsText()
        val parsed = runCatching { json.decodeFromString<IdentityApiErrorEnvelopeDto>(body).error }.getOrNull()
        return IdentityApiException(
            errorCode = parsed?.code ?: "HTTP_${response.status.value}",
            message = parsed?.message ?: response.status.description.ifBlank { fallback },
        )
    }

    private fun HttpStatusCode.isUnavailableStatus(): Boolean = this == HttpStatusCode.NotImplemented || this == HttpStatusCode.Conflict
}

@Serializable
data class PlcPublicationStatusDto(
    val username: String,
    val state: String,
)

@Serializable
data class PlcPublicationHistoryDto(
    val updates: Int = 0,
    val signingChanges: Int = 0,
    val recoveryChanges: Int = 0,
    val previousUsernames: List<String> = emptyList(),
)

@Serializable
data class PlcPublicationReviewDto(
    val reviewId: String,
    val username: String,
    val history: PlcPublicationHistoryDto = PlcPublicationHistoryDto(),
    val passkey: PasskeyAuthenticationOptions,
)

@Serializable
data class PlcPublicationConfirmRequestDto(
    val reviewId: String,
    val challenge: String,
    val credential: PasskeyAuthenticationResponse,
)

@Serializable
data class ConnectedAppDto(
    val clientId: String,
    val clientName: String,
    val scope: String,
    val grantedAt: String,
    val expiresAt: String,
    val sessionCount: Int,
    val clientLogoUri: String? = null,
)

@Serializable
data class ConnectedAppsResponseDto(
    val success: Boolean,
    val data: List<ConnectedAppDto>,
)

@Serializable
data class RevokeConnectedAppRequestDto(
    val clientId: String,
)

@Serializable
data class RevokeConnectedAppDataDto(
    val clientId: String,
    val revokedCount: Int,
)

@Serializable
data class RevokeConnectedAppResponseDto(
    val success: Boolean,
    val data: RevokeConnectedAppDataDto,
)

@Serializable
data class RevokeAllConnectedAppsDataDto(
    val revokedCount: Int,
)

@Serializable
data class RevokeAllConnectedAppsResponseDto(
    val success: Boolean,
    val data: RevokeAllConnectedAppsDataDto,
)

@Serializable
data class AppPasswordSummaryDto(
    val id: String,
    val name: String,
    val createdAt: String,
)

@Serializable
data class AppPasswordListDto(
    val passwords: List<AppPasswordSummaryDto>,
)

@Serializable
data class AppPasswordReviewRequestDto(
    val name: String,
)

@Serializable
data class AppPasswordCreateRequestDto(
    val name: String,
    val challenge: String,
    val credential: PasskeyAuthenticationResponse,
)

@Serializable
class AppPasswordSecretDto(
    val password: String,
) {
    override fun toString(): String = "AppPasswordSecretDto(password=REDACTED)"
}

@Serializable
private data class IdentityApiErrorEnvelopeDto(
    val error: IdentityApiErrorBodyDto? = null,
)

@Serializable
private data class IdentityApiErrorBodyDto(
    val code: String? = null,
    val message: String? = null,
)
