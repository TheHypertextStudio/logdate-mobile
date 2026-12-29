package app.logdate.server.atproto.migration

import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import studio.hypertext.atproto.plc.PlcService

@Serializable
enum class BlueskyMigrationMode(
    val wireValue: String,
) {
    @SerialName("identity_only")
    IDENTITY_ONLY("identity_only"),

    @SerialName("full_repo")
    FULL_REPO("full_repo"),
}

@Serializable
enum class BlueskyMigrationPhase(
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
data class BlueskyMigrationInspectRequest(
    val handle: String,
    val sourcePdsUrl: String? = null,
    val identifier: String? = null,
    val password: String,
) {
    // Redact the transient source password so accidental logging cannot leak it.
    override fun toString(): String =
        "BlueskyMigrationInspectRequest(handle=$handle, sourcePdsUrl=$sourcePdsUrl, identifier=$identifier, password=[REDACTED])"
}

@Serializable
data class BlueskyMigrationInspectData(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val recommendedMode: BlueskyMigrationMode = BlueskyMigrationMode.IDENTITY_ONLY,
    val maxRepoBytes: Long,
    val estimatedRepoBytes: Long? = null,
    val blobCount: Int = 0,
    val repoActive: Boolean = true,
    val repoRev: String? = null,
    val currentRotationKeys: List<String> = emptyList(),
    val currentPdsEndpoint: String? = null,
    val phase: BlueskyMigrationPhase = BlueskyMigrationPhase.INSPECTED,
)

@Serializable
data class BlueskyMigrationInspectResponse(
    val success: Boolean = true,
    val data: BlueskyMigrationInspectData,
)

@Serializable
data class BlueskyMigrationStageRequest(
    val migrationId: String,
    val mode: BlueskyMigrationMode = BlueskyMigrationMode.IDENTITY_ONLY,
)

@Serializable
data class PlannedDidCredentials(
    val rotationKeys: List<String>,
    val alsoKnownAs: List<String>,
    val verificationMethods: Map<String, String>,
    val services: Map<String, PlcService>,
)

@Serializable
data class BlueskyMigrationStageData(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
    val reservedSigningKey: String,
    val importedRecords: Int = 0,
    val importedBlobs: Int = 0,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
    val plcTokenRequested: Boolean = true,
    val plannedCredentials: PlannedDidCredentials,
    val passkey: PasskeyAuthenticationOptions,
)

@Serializable
data class BlueskyMigrationStageResponse(
    val success: Boolean = true,
    val data: BlueskyMigrationStageData,
)

@Serializable
data class BlueskyMigrationCompleteRequest(
    val migrationId: String,
    val plcToken: String,
    val challenge: String,
    val credential: PasskeyAuthenticationResponse,
) {
    // Redact the one-time PLC confirmation token from string representations.
    override fun toString(): String = "BlueskyMigrationCompleteRequest(migrationId=$migrationId, plcToken=[REDACTED], challenge=[REDACTED])"
}

@Serializable
data class BlueskyMigrationCompleteData(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
    val logdatePdsActivated: Boolean,
    val sourceDeactivated: Boolean,
    val sourceDeactivationNote: String? = null,
    val rotationKeys: List<String>,
    val importedRecords: Int = 0,
    val importedBlobs: Int = 0,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
)

@Serializable
data class BlueskyMigrationCompleteResponse(
    val success: Boolean = true,
    val data: BlueskyMigrationCompleteData,
)

@Serializable
data class BlueskyMigrationStatusData(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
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
data class BlueskyMigrationStatusResponse(
    val success: Boolean = true,
    val data: BlueskyMigrationStatusData,
)

internal sealed class MigrationException(
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

internal class MigrationValidationException(
    message: String,
    cause: Throwable? = null,
) : MigrationException("MIGRATION_INVALID_REQUEST", message, cause)

internal class MigrationAuthFailedException(
    message: String,
    cause: Throwable? = null,
) : MigrationException("MIGRATION_SOURCE_AUTH_FAILED", message, cause)

internal class MigrationConfirmationFailedException(
    message: String,
    cause: Throwable? = null,
) : MigrationException("MIGRATION_CONFIRMATION_FAILED", message, cause)

internal class MigrationNotFoundException(
    message: String,
) : MigrationException("MIGRATION_NOT_FOUND", message)

internal class MigrationConflictException(
    message: String,
) : MigrationException("MIGRATION_CONFLICT", message)

internal class MigrationQuotaExceededException(
    message: String,
) : MigrationException("MIGRATION_QUOTA_EXCEEDED", message)

internal class MigrationUpstreamException(
    message: String,
    cause: Throwable? = null,
) : MigrationException("MIGRATION_UPSTREAM_FAILED", message, cause)
