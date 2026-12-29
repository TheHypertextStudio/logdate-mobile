package app.logdate.client.repository.account

import app.logdate.shared.model.PasskeyAuthenticationOptions

/**
 * Coordinates the gated inbound migration from an external Bluesky PDS to this LogDate server.
 *
 * Passwords and PLC email confirmation codes are strictly transient inputs and are never persisted
 * or logged by implementations.
 */
interface BlueskyMigrationRepository {
    /** Checks whether migration is enabled for this server and account, plus any active session. */
    suspend fun checkAvailability(): Result<BlueskyMigrationAvailability>

    suspend fun getStatus(migrationId: String? = null): Result<BlueskyMigrationStatus>

    suspend fun inspect(
        handle: String,
        sourcePdsUrl: String?,
        identifier: String?,
        password: String,
    ): Result<BlueskyMigrationInspection>

    suspend fun stage(
        migrationId: String,
        mode: BlueskyMigrationMode,
    ): Result<BlueskyMigrationStageResult>

    suspend fun complete(
        migrationId: String,
        plcToken: String,
        passkey: PasskeyAuthenticationOptions,
    ): Result<BlueskyMigrationCompletion>
}

enum class BlueskyMigrationMode {
    IDENTITY_ONLY,
    FULL_REPO,
}

enum class BlueskyMigrationPhase {
    INSPECTED,
    STAGING,
    AWAITING_CONFIRMATION,
    UPDATING_DIRECTORY,
    ACTIVATING,
    COMPLETE,
    FAILED,
}

sealed interface BlueskyMigrationAvailability {
    /** Server flag is off or account lacks beta access. */
    data object Unavailable : BlueskyMigrationAvailability

    /** Server and account can run migration; [activeMigration] is set if one exists. */
    data class Available(
        val activeMigration: BlueskyMigrationStatus? = null,
    ) : BlueskyMigrationAvailability
}

data class BlueskyMigrationServiceEndpoint(
    val type: String,
    val endpoint: String,
)

data class PlannedDidCredentials(
    val rotationKeys: List<String>,
    val alsoKnownAs: List<String>,
    val verificationMethods: Map<String, String>,
    val services: Map<String, BlueskyMigrationServiceEndpoint>,
)

data class BlueskyMigrationInspection(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val recommendedMode: BlueskyMigrationMode,
    val maxRepoBytes: Long,
    val estimatedRepoBytes: Long?,
    val blobCount: Int,
    val repoActive: Boolean,
    val repoRev: String?,
    val currentRotationKeys: List<String>,
    val currentPdsEndpoint: String?,
    val phase: BlueskyMigrationPhase,
)

data class BlueskyMigrationStageResult(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
    val reservedSigningKey: String,
    val importedRecords: Int,
    val importedBlobs: Int,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
    val plcTokenRequested: Boolean,
    val plannedCredentials: PlannedDidCredentials,
    val passkey: PasskeyAuthenticationOptions,
)

data class BlueskyMigrationCompletion(
    val migrationId: String,
    val did: String,
    val handle: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
    val logdatePdsActivated: Boolean,
    val sourceDeactivated: Boolean,
    val sourceDeactivationNote: String?,
    val rotationKeys: List<String>,
    val importedRecords: Int,
    val importedBlobs: Int,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
)

data class BlueskyMigrationStatus(
    val migrationId: String,
    val did: String,
    val handle: String,
    val sourcePdsUrl: String,
    val mode: BlueskyMigrationMode,
    val phase: BlueskyMigrationPhase,
    val estimatedRepoBytes: Long?,
    val blobCount: Int,
    val importedRecords: Int,
    val importedBlobs: Int,
    val importedCollectionCounts: Map<String, Int> = emptyMap(),
    val reservedSigningKey: String?,
    val sourceDeactivated: Boolean?,
    val sourceDeactivationNote: String?,
    val failureReason: String?,
    val updatedAt: String,
)

enum class BlueskyMigrationFailure {
    UNAVAILABLE,
    NOT_FOUND,
    SOURCE_AUTH_FAILED,
    QUOTA_EXCEEDED,
    CONFIRMATION_FAILED,
    CONFLICT,
    INVALID_REQUEST,
    PASSKEY_CANCELLED,
    PASSKEY_UNAVAILABLE,
    PASSKEY_FAILED,
    SIGNED_OUT,
    UNREACHABLE,
    FAILED,
}

class BlueskyMigrationException(
    val failure: BlueskyMigrationFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
