package app.logdate.client.repository.account

import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import kotlinx.serialization.Serializable

/**
 * First-party account management for opt-in public Atmosphere identity (`did:plc`), connected
 * third-party OAuth apps, and app passwords.
 *
 * Server responses of `501` or `409` map to typed `Unavailable` results so clients can keep
 * these sections cleanly hidden when the server flag is off or the account is not eligible.
 */
interface AtmosphereIdentityRepository {
    suspend fun getPublicationStatus(): Result<PublicationStatusResult>

    suspend fun beginPublicationReview(): Result<PublicationReviewResult>

    suspend fun confirmPublication(
        reviewId: String,
        challenge: String,
        credential: PasskeyAuthenticationResponse,
    ): Result<PublicationConfirmResult>

    suspend fun listConnectedApps(): Result<ConnectedAppsResult>

    suspend fun revokeConnectedApp(clientId: String): Result<RevokeConnectedAppResult>

    suspend fun revokeAllConnectedApps(): Result<RevokeAllConnectedAppsResult>

    suspend fun listAppPasswords(): Result<AppPasswordsResult>

    suspend fun beginAppPasswordReview(name: String): Result<AppPasswordReviewResult>

    suspend fun createAppPassword(
        name: String,
        challenge: String,
        credential: PasskeyAuthenticationResponse,
    ): Result<AppPasswordCreateResult>

    suspend fun revokeAppPassword(id: String): Result<Unit>
}

/** Platform passkey confirmation helper for Atmosphere identity and app-password actions. */
fun interface AtmospherePasskeyConfirmer {
    suspend fun confirm(options: PasskeyAuthenticationOptions): Result<PasskeyAuthenticationResponse>
}

enum class PublicationState(
    val wireValue: String,
) {
    PRIVATE("private"),
    PENDING("pending"),
    PUBLIC("public"),
    NEEDS_ATTENTION("needs_attention"),
    ;

    companion object {
        fun fromWireValue(value: String): PublicationState = entries.firstOrNull { it.wireValue == value } ?: NEEDS_ATTENTION
    }
}

@Serializable
data class PublicationStatus(
    val username: String,
    val state: PublicationState,
)

sealed interface PublicationStatusResult {
    data class Available(
        val status: PublicationStatus,
    ) : PublicationStatusResult

    data object Unavailable : PublicationStatusResult
}

@Serializable
data class PublicationHistory(
    val updates: Int = 0,
    val signingChanges: Int = 0,
    val recoveryChanges: Int = 0,
    val previousUsernames: List<String> = emptyList(),
)

data class PublicationReviewPrompt(
    val reviewId: String,
    val username: String,
    val history: PublicationHistory,
    val passkey: PasskeyAuthenticationOptions,
)

sealed interface PublicationReviewResult {
    data class Ready(
        val prompt: PublicationReviewPrompt,
    ) : PublicationReviewResult

    data object Unavailable : PublicationReviewResult
}

sealed interface PublicationConfirmResult {
    data object Pending : PublicationConfirmResult

    data object ConfirmationFailed : PublicationConfirmResult

    data object Unavailable : PublicationConfirmResult
}

@Serializable
data class ConnectedApp(
    val clientId: String,
    val clientName: String,
    val scope: String,
    val grantedAt: String,
    val expiresAt: String,
    val sessionCount: Int,
    val clientLogoUri: String? = null,
)

sealed interface ConnectedAppsResult {
    data class Available(
        val apps: List<ConnectedApp>,
    ) : ConnectedAppsResult

    data object Unavailable : ConnectedAppsResult
}

@Serializable
data class RevokeConnectedAppResult(
    val clientId: String,
    val revokedCount: Int,
)

@Serializable
data class RevokeAllConnectedAppsResult(
    val revokedCount: Int,
)

@Serializable
data class AppPasswordSummary(
    val id: String,
    val name: String,
    val createdAt: String,
)

sealed interface AppPasswordsResult {
    data class Available(
        val passwords: List<AppPasswordSummary>,
    ) : AppPasswordsResult

    data object Unavailable : AppPasswordsResult
}

sealed interface AppPasswordReviewResult {
    data class Ready(
        val options: PasskeyAuthenticationOptions,
    ) : AppPasswordReviewResult

    data object Unavailable : AppPasswordReviewResult
}

/**
 * One-time generated app password secret. Never persist this value or print it in logs.
 */
class CreatedAppPassword(
    val password: String,
) {
    override fun toString(): String = "CreatedAppPassword(password=REDACTED)"

    override fun equals(other: Any?): Boolean = other is CreatedAppPassword && password == other.password

    override fun hashCode(): Int = password.hashCode()
}

sealed interface AppPasswordCreateResult {
    data class Created(
        val secret: CreatedAppPassword,
    ) : AppPasswordCreateResult

    data object Unavailable : AppPasswordCreateResult
}
