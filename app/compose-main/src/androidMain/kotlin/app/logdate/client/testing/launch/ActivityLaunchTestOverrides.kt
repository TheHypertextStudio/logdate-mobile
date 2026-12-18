package app.logdate.client.testing.launch

import androidx.navigation3.runtime.NavKey
import app.logdate.client.testing.navigation.NavigationTestDestination
import app.logdate.client.testing.onboarding.OnboardingTestFixture

/**
 * Process-local launch overrides for instrumented tests that need MainActivity
 * to start from a stable app state without replaying a longer setup flow.
 */
object ActivityLaunchTestOverrides {
    var onboardingFixture: OnboardingTestFixture? = null
    var navigationDestination: NavigationTestDestination? = null

    /** Any registered destination to open directly; takes precedence over [navigationDestination]. */
    var navKey: NavKey? = null

    fun clear() {
        onboardingFixture = null
        navigationDestination = null
        navKey = null
    }
}
