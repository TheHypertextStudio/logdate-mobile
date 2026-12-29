package app.logdate.client.networking

import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.model.ApiErrorResponse
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Client for authenticated inbound Atmosphere-to-LogDate migration APIs under `/api/v1/identity/migration`.
 */
interface BlueskyMigrationApiClientContract {
    suspend fun getStatus(
        accessToken: String,
        migrationId: String? = null,
    ): Result<BlueskyMigrationStatusDataDto>

    suspend fun inspect(
        accessToken: String,
        request: BlueskyMigrationInspectRequestDto,
    ): Result<BlueskyMigrationInspectDataDto>

    suspend fun stage(
        accessToken: String,
        request: BlueskyMigrationStageRequestDto,
    ): Result<BlueskyMigrationStageDataDto>

    suspend fun complete(
        accessToken: String,
        request: BlueskyMigrationCompleteRequestDto,
    ): Result<BlueskyMigrationCompleteDataDto>
}

class BlueskyMigrationApiClient(
    private val httpClient: HttpClient,
    private val configRepository: LogDateConfigRepository,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        },
) : BlueskyMigrationApiClientContract {
    private suspend fun getBaseUrl(): String = configRepository.apiBaseUrl.first().trimEnd('/')

    override suspend fun getStatus(
        accessToken: String,
        migrationId: String?,
    ): Result<BlueskyMigrationStatusDataDto> =
        request(
            request = { token ->
                val path =
                    if (migrationId.isNullOrBlank()) {
                        "${getBaseUrl()}/identity/migration/status"
                    } else {
                        "${getBaseUrl()}/identity/migration/${migrationId.trim()}"
                    }
                get(path) {
                    header("Authorization", "Bearer $token")
                }
            },
            success = { payload -> json.decodeFromString<BlueskyMigrationStatusResponseDto>(payload).data },
            failureMessage = "Failed to load Bluesky migration status",
            accessToken = accessToken,
        )

    override suspend fun inspect(
        accessToken: String,
        request: BlueskyMigrationInspectRequestDto,
    ): Result<BlueskyMigrationInspectDataDto> =
        request(
            request = { token ->
                post("${getBaseUrl()}/identity/migration/inspect") {
                    header("Authorization", "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            success = { payload -> json.decodeFromString<BlueskyMigrationInspectResponseDto>(payload).data },
            failureMessage = "Failed to inspect Bluesky account",
            accessToken = accessToken,
        )

    override suspend fun stage(
        accessToken: String,
        request: BlueskyMigrationStageRequestDto,
    ): Result<BlueskyMigrationStageDataDto> =
        request(
            request = { token ->
                post("${getBaseUrl()}/identity/migration/stage") {
                    header("Authorization", "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            success = { payload -> json.decodeFromString<BlueskyMigrationStageResponseDto>(payload).data },
            failureMessage = "Failed to stage Bluesky migration",
            accessToken = accessToken,
        )

    override suspend fun complete(
        accessToken: String,
        request: BlueskyMigrationCompleteRequestDto,
    ): Result<BlueskyMigrationCompleteDataDto> =
        request(
            request = { token ->
                post("${getBaseUrl()}/identity/migration/complete") {
                    header("Authorization", "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            success = { payload -> json.decodeFromString<BlueskyMigrationCompleteResponseDto>(payload).data },
            failureMessage = "Failed to complete Bluesky migration",
            accessToken = accessToken,
        )

    private suspend fun <T> request(
        request: suspend HttpClient.(String) -> HttpResponse,
        success: (String) -> T,
        failureMessage: String,
        accessToken: String,
    ): Result<T> =
        try {
            val response = httpClient.request(accessToken)
            val payload = response.bodyAsText()
            if (response.status.value in 200..299) {
                Result.success(success(payload))
            } else {
                val parsed = runCatching { json.decodeFromString<ApiErrorResponse>(payload) }.getOrNull()
                val code = parsed?.error?.code ?: "HTTP_${response.status.value}"
                val message = parsed?.error?.message ?: failureMessage
                Result.failure(BlueskyMigrationApiException(response.status.value, code, message))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e(failureMessage, error)
            Result.failure(BlueskyMigrationApiException(null, "NETWORK_ERROR", failureMessage, error))
        }
}

class BlueskyMigrationApiException(
    val httpStatus: Int?,
    val errorCode: String,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

@Serializable
enum class BlueskyMigrationModeDto(
    val wireValue: String,
) {
    @SerialName("identity_only")
    IDENTITY_ONLY("identity_only"),

    @SerialName("full_repo")
    FULL_REPO("full_repo"),
}

@Serializable
enum class BlueskyMigrationPhaseDto(
    val wireValue: String,
) {
    @SerialName("inspected")
    INSPECTED("inspected"),

    @SerialName("staging")
    STAGING("staging"),

    @SerialName("awaiting_confirmation")
    AWAITING_CONFIRMATION("awaiting_confirmation"),

    @SerialName("updating_directory")
    UPDATING_DIRECTORY("updating_directory"),

    @SerialName("activating")
    ACTIVATING("activating"),

    @SerialName("complete")
    COMPLETE("complete"),

    @SerialName("failed")
    FAILED("failed"),
}

@Serializable
data class BlueskyMigrationServiceDto(
    val type: String,
    val endpoint: String,
)

@Serializable
data class PlannedDidCredentialsDto(
    val rotationKeys: List<String>,
    val alsoKnownAs: List<String>,
    val verificationMethods: Map<String, String>,
    val services: Map<String, BlueskyMigrationServiceDto>,
)

@Serializable
data class BlueskyMigrationInspectRequestDto(
    val handle: String,
    val sourcePdsUrl: String? = null,
    val identifier: String? = null,
    val password: String,
) {
    // Redact the transient source password so accidental logging cannot leak it.
    override fun toString(): String =
        "BlueskyMigrationInspectRequestDto(handle=$handle, sourcePdsUrl=$sourcePdsUrl, identifier=$identifier, password=[REDACTED])"
}

@Serializable
data class BlueskyMigrationInspectDataDto(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val recommendedMode: BlueskyMigrationModeDto = BlueskyMigrationModeDto.IDENTITY_ONLY,
    val maxRepoBytes: Long,
    val estimatedRepoBytes: Long? = null,
    val blobCount: Int = 0,
    val repoActive: Boolean = true,
    val repoRev: String? = null,
    val currentRotationKeys: List<String> = emptyList(),
    val currentPdsEndpoint: String? = null,
    val phase: BlueskyMigrationPhaseDto = BlueskyMigrationPhaseDto.INSPECTED,
)

@Serializable
data class BlueskyMigrationInspectResponseDto(
    val success: Boolean = true,
    val data: BlueskyMigrationInspectDataDto,
)

@Serializable
data class BlueskyMigrationStageRequestDto(
    val migrationId: String,
    val mode: BlueskyMigrationModeDto = BlueskyMigrationModeDto.IDENTITY_ONLY,
)

@Serializable
data class BlueskyMigrationStageDataDto(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationModeDto,
    val phase: BlueskyMigrationPhaseDto,
    val reservedSigningKey: String,
    val importedRecords: Int = 0,
    val importedBlobs: Int = 0,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
    val plcTokenRequested: Boolean = true,
    val plannedCredentials: PlannedDidCredentialsDto,
    val passkey: PasskeyAuthenticationOptions,
)

@Serializable
data class BlueskyMigrationStageResponseDto(
    val success: Boolean = true,
    val data: BlueskyMigrationStageDataDto,
)

@Serializable
data class BlueskyMigrationCompleteRequestDto(
    val migrationId: String,
    val plcToken: String,
    val challenge: String,
    val credential: PasskeyAuthenticationResponse,
) {
    // Redact the one-time PLC confirmation token and passkey challenge from string representations.
    override fun toString(): String =
        "BlueskyMigrationCompleteRequestDto(migrationId=$migrationId, plcToken=[REDACTED], challenge=[REDACTED])"
}

@Serializable
data class BlueskyMigrationCompleteDataDto(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationModeDto,
    val phase: BlueskyMigrationPhaseDto,
    val logdatePdsActivated: Boolean,
    val sourceDeactivated: Boolean,
    val sourceDeactivationNote: String? = null,
    val rotationKeys: List<String>,
    val importedRecords: Int = 0,
    val importedBlobs: Int = 0,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
)

@Serializable
data class BlueskyMigrationCompleteResponseDto(
    val success: Boolean = true,
    val data: BlueskyMigrationCompleteDataDto,
)

@Serializable
data class BlueskyMigrationStatusDataDto(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val mode: BlueskyMigrationModeDto,
    val phase: BlueskyMigrationPhaseDto,
    val estimatedRepoBytes: Long? = null,
    val blobCount: Int = 0,
    val importedRecords: Int = 0,
    val importedBlobs: Int = 0,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
    val reservedSigningKey: String? = null,
    val sourceDeactivated: Boolean? = null,
    val sourceDeactivationNote: String? = null,
    val failureReason: String? = null,
    val updatedAt: String,
)

@Serializable
data class BlueskyMigrationStatusResponseDto(
    val success: Boolean = true,
    val data: BlueskyMigrationStatusDataDto,
)
