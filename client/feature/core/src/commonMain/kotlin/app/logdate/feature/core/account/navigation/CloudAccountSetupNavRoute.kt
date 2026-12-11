package app.logdate.feature.core.account.navigation

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.account.BlueskySignInScreen
import app.logdate.feature.core.account.CloudAccountOnboardingScreen
import app.logdate.feature.core.account.CloudAccountOnboardingViewModel
import app.logdate.feature.core.account.OnboardingStep
import app.logdate.ui.navigation.taggedEntry
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

/**
 * Top-level cloud account setup flow opened from the Settings screen ("Sign in to LogDate
 * Cloud", "Create a cloud account") and from `SyncSettingsScreen`. Reuses the same
 * `CloudAccountOnboardingScreen` the in-onboarding step uses; the only knob is whether to
 * jump directly to the sign-in step instead of starting at the welcome screen.
 */
@Serializable
data class CloudAccountSetupRoute(
    val startOnSignIn: Boolean = false,
) : NavKey

/** Registers the cloud account setup entry. */
fun EntryProviderScope<NavKey>.cloudAccountSetupEntry(
    onAccountCreated: () -> Unit,
    onSkipped: () -> Unit,
    onBack: () -> Unit,
    onSignedIn: () -> Unit = onAccountCreated,
    metadata: Map<String, Any> = emptyMap(),
    onContinueWithBluesky: (() -> Unit)? = null,
    onBlueskyAccountCreated: () -> Unit = onAccountCreated,
) {
    taggedEntry<BlueskySignInRoute>(metadata = metadata) { route ->
        BlueskySignInScreen(route.attemptId, onBlueskyAccountCreated, onBack)
    }
    taggedEntry<CloudAccountSetupRoute>(metadata = metadata) { route ->
        val viewModel: CloudAccountOnboardingViewModel = koinViewModel()
        // Set before the first frame, so the flow opens on sign-in instead of showing its
        // welcome step for a frame and then animating away from it. Once per visit, not again
        // after the activity is recreated.
        rememberSaveable(route.startOnSignIn) {
            if (route.startOnSignIn) viewModel.setInitialStep(OnboardingStep.SignIn)
            true
        }
        CloudAccountOnboardingScreen(
            viewModel = viewModel,
            onAccountCreated = onAccountCreated,
            onSignedIn = onSignedIn,
            onSkipOnboarding = onSkipped,
            onBack = onBack,
            onContinueWithBluesky = onContinueWithBluesky,
        )
    }
}
