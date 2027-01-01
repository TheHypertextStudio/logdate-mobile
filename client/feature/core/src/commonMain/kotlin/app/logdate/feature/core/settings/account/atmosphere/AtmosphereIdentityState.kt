package app.logdate.feature.core.settings.account.atmosphere

import app.logdate.client.repository.account.AppPasswordSummary
import app.logdate.client.repository.account.AtmosphereIdentityRepository
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.client.repository.account.ConnectedAppsResult
import app.logdate.client.repository.account.PublicationReviewPrompt
import app.logdate.client.repository.account.PublicationState
import app.logdate.client.repository.account.PublicationStatusResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Lightweight summary used on the Account screen to show or hide Atmosphere entries. */
data class AtmosphereEntrySummary(
    val publicationState: PublicationState?,
    val username: String?,
    val connectedAppsAvailable: Boolean,
    val connectedAppCount: Int? = null,
)

/** Which publication state the Atmosphere Identity section shows. */
sealed interface PublicationSectionState {
    data object Hidden : PublicationSectionState

    data class Loaded(
        val username: String,
        val state: PublicationState,
    ) : PublicationSectionState

    data object Failed : PublicationSectionState
}

/** Which connected apps state the screen shows. */
sealed interface ConnectedAppsSectionState {
    data object Hidden : ConnectedAppsSectionState

    data class Loaded(
        val apps: List<ConnectedApp>,
    ) : ConnectedAppsSectionState

    data object Failed : ConnectedAppsSectionState
}

/** Which app passwords state the screen shows. */
sealed interface AppPasswordsSectionState {
    data object Hidden : AppPasswordsSectionState

    data class Loaded(
        val passwords: List<AppPasswordSummary>,
    ) : AppPasswordsSectionState

    data object Failed : AppPasswordsSectionState
}

/** In-flight action inside the Atmosphere Identity screen. */
sealed interface AtmosphereAction {
    data object Idle : AtmosphereAction

    data object Loading : AtmosphereAction

    data object ReviewingPublication : AtmosphereAction

    data object ConfirmingPublication : AtmosphereAction

    data class RevokingApp(
        val clientId: String,
    ) : AtmosphereAction

    data object RevokingAllApps : AtmosphereAction

    data object CreatingAppPassword : AtmosphereAction

    data class RevokingAppPassword(
        val id: String,
    ) : AtmosphereAction
}

/** One-time password display payload. Never persisted, logged, or rendered in `toString()`. */
class OneTimeAppPassword(
    val name: String,
    val password: String,
) {
    override fun toString(): String = "OneTimeAppPassword(name=$name, password=REDACTED)"

    override fun equals(other: Any?): Boolean = other is OneTimeAppPassword && name == other.name && password == other.password

    override fun hashCode(): Int = 31 * name.hashCode() + password.hashCode()
}

/** User-visible feedback banner shown after an action finishes or fails. */
sealed interface AtmosphereFeedback {
    data object PublicationPending : AtmosphereFeedback

    data object PublicationFailed : AtmosphereFeedback

    data class AppDisconnected(
        val clientName: String,
    ) : AtmosphereFeedback

    data object AllAppsDisconnected : AtmosphereFeedback

    data class AppPasswordRevoked(
        val name: String,
    ) : AtmosphereFeedback

    data object AppPasswordNameRequired : AtmosphereFeedback

    data object PasskeyFailed : AtmosphereFeedback

    data object ActionFailed : AtmosphereFeedback
}

/** Full UI state for Atmosphere Identity, Connected Apps, and App Passwords. */
data class AtmosphereIdentityUiState(
    val publication: PublicationSectionState = PublicationSectionState.Hidden,
    val connectedApps: ConnectedAppsSectionState = ConnectedAppsSectionState.Hidden,
    val appPasswords: AppPasswordsSectionState = AppPasswordsSectionState.Hidden,
    val activeAction: AtmosphereAction = AtmosphereAction.Idle,
    val pendingPublicationReview: PublicationReviewPrompt? = null,
    val oneTimeAppPassword: OneTimeAppPassword? = null,
    val feedback: AtmosphereFeedback? = null,
    val hasLoaded: Boolean = false,
) {
    val isBusy: Boolean
        get() = activeAction != AtmosphereAction.Idle

    val isAvailable: Boolean
        get() =
            publication is PublicationSectionState.Loaded ||
                connectedApps is ConnectedAppsSectionState.Loaded ||
                appPasswords is AppPasswordsSectionState.Loaded

    /**
     * Whether the publishing screen should ask the server for a review by itself. After a failure it waits for the
     * person to try again, so an unreachable server isn't asked over and over and the error stays on screen.
     */
    val shouldBeginPublicationReview: Boolean
        get() {
            val publicationState = (publication as? PublicationSectionState.Loaded)?.state
            return hasLoaded &&
                !isBusy &&
                feedback == null &&
                pendingPublicationReview == null &&
                (publicationState == PublicationState.PRIVATE || publicationState == PublicationState.NEEDS_ATTENTION)
        }

    val canCreateAppPassword: Boolean
        get() =
            (publication as? PublicationSectionState.Loaded)?.state == PublicationState.PUBLIC &&
                appPasswords is AppPasswordsSectionState.Loaded
}

/** Callbacks driving the Atmosphere Identity screen. */
data class AtmosphereIdentityActions(
    val onBack: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onBeginPublicationReview: () -> Unit = {},
    val onConfirmPublication: () -> Unit = {},
    val onDismissPublicationReview: () -> Unit = {},
    val onRevokeApp: (ConnectedApp) -> Unit = {},
    val onRevokeAllApps: () -> Unit = {},
    val onCreateAppPassword: (name: String) -> Unit = {},
    val onDismissOneTimePassword: () -> Unit = {},
    val onRevokeAppPassword: (AppPasswordSummary) -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
)

/** Loads a lightweight availability summary so the Account screen hides rows cleanly on 501/409. */
suspend fun loadAtmosphereEntrySummary(repository: AtmosphereIdentityRepository): AtmosphereEntrySummary? =
    coroutineScope {
        val pubDeferred = async { repository.getPublicationStatus() }
        val appsDeferred = async { repository.listConnectedApps() }
        val pub =
            pubDeferred
                .await()
                .getOrNull() as? PublicationStatusResult.Available
        val apps =
            appsDeferred
                .await()
                .getOrNull() as? ConnectedAppsResult.Available
        if (pub == null && apps == null) {
            null
        } else {
            AtmosphereEntrySummary(
                publicationState = pub?.status?.state,
                username = pub?.status?.username,
                connectedAppsAvailable = apps != null,
                connectedAppCount = apps?.apps?.size,
            )
        }
    }
