package app.logdate.navigation

import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.account.navigation.BlueskySignInRoute
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.navigation.BaseRoute
import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.onboarding.navigation.FirstEntryImportOffer
import app.logdate.feature.onboarding.navigation.FirstEntryMemorySelection
import app.logdate.feature.onboarding.navigation.OnboardingBaseRoute
import app.logdate.feature.onboarding.navigation.OnboardingComplete
import app.logdate.feature.onboarding.navigation.OnboardingStart
import app.logdate.feature.onboarding.navigation.WelcomeBack

/**
 * What the launch lifecycle should do to the back stack once global UI state resolves.
 */
sealed interface NavBootstrapAction {
    /** Keep the back stack exactly as-is. */
    data object None : NavBootstrapAction

    /** Replace the stack with [key], then append [pendingKey] when the user is eligible. */
    data class ResetTo(
        val key: NavKey,
        val pendingKey: NavKey? = null,
    ) : NavBootstrapAction
}

/**
 * Decides how to bootstrap [backStack] for the resolved onboarding and lock state.
 *
 * The back stack survives activity recreation (rotation, theme change, process death) via
 * `rememberNavBackStack`, so this only replaces a stack that is still on the [BaseRoute]
 * placeholder or is stranded in a flow the user has since left. A pending destination joins the
 * initial Home reset so it can open without briefly showing an empty Home. A stack the user
 * actually navigated is never discarded.
 */
fun resolveNavBootstrapAction(
    backStack: List<NavKey>,
    isOnboarded: Boolean,
    requiresUnlock: Boolean,
    pendingNavKey: NavKey? = null,
): NavBootstrapAction {
    val top = backStack.lastOrNull()
    if (!isOnboarded) {
        return if (top is OnboardingBaseRoute || top is BlueskySignInRoute ||
            (top is EntryEditorRoute && top.firstEntry) ||
            top == OnboardingFirstEntryRoute
        ) {
            NavBootstrapAction.None
        } else {
            NavBootstrapAction.ResetTo(OnboardingStart)
        }
    }
    if (requiresUnlock) return NavBootstrapAction.None
    if (top == OnboardingComplete ||
        top == WelcomeBack ||
        top == FirstEntryImportOffer ||
        top == FirstEntryMemorySelection
    ) {
        return NavBootstrapAction.None
    }
    return if (top == null || top == BaseRoute || top is OnboardingBaseRoute) {
        NavBootstrapAction.ResetTo(HomeRoute, pendingKey = pendingNavKey)
    } else {
        NavBootstrapAction.None
    }
}

/**
 * Picks the initial back stack root so returning, unlocked launches without a pending route
 * render [HomeRoute] on the first composition instead of flashing [BaseRoute].
 */
fun initialNavRoot(
    isOnboarded: Boolean,
    requiresUnlock: Boolean,
    pendingNavKey: NavKey? = null,
): NavKey =
    if (isOnboarded && !requiresUnlock && pendingNavKey == null) {
        HomeRoute
    } else {
        BaseRoute
    }
