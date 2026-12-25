package app.logdate.client.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation3.runtime.NavKey
import app.logdate.client.MainActivity
import app.logdate.client.testing.launch.ActivityLaunchTestOverrides
import app.logdate.client.testing.onboarding.OnboardingTestFixture
import app.logdate.ui.navigation.ROUTE_LOADING_TAG
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.junit.runners.model.Statement
import org.koin.dsl.module

/**
 * Opens every registered destination on a real device, cold, and fails when one crashes or draws nothing.
 *
 * A screen that waits on data with an early return shows a blank page; this suite turns that into a failed run
 * instead of a report from the person using the app. Each destination gets [FIRST_CONTENT_TIMEOUT_MILLIS] to show
 * any text, icon description or the shared route loading state.
 */
@RunWith(Parameterized::class)
class RouteSmokeE2ETest(
    @Suppress("UNUSED_PARAMETER") name: String,
    destination: NavKey,
) {
    private val koinRule = OnboardingKoinModuleOverrideRule(module {})
    private val launchRule = RouteLaunchRule(destination)
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(koinRule).around(launchRule).around(composeRule)

    @Test(timeout = 30_000)
    fun destinationDrawsContentOnItsFirstSeconds() {
        // Wait for Activity startup and Koin initialization before timing the screen's first draw,
        // so cold-starting MainActivity on the first case does not consume the whole content budget.
        composeRule.waitUntil(timeoutMillis = ACTIVITY_LAUNCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(anyNode, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        composeRule.waitUntil(timeoutMillis = FIRST_CONTENT_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(visibleContent, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private class RouteLaunchRule(
        private val destination: NavKey,
    ) : TestRule {
        override fun apply(
            base: Statement,
            description: Description,
        ): Statement =
            object : Statement() {
                override fun evaluate() {
                    ActivityLaunchTestOverrides.onboardingFixture = OnboardingTestFixture.ONBOARDED_HOME
                    ActivityLaunchTestOverrides.navKey = destination
                    try {
                        base.evaluate()
                    } finally {
                        ActivityLaunchTestOverrides.clear()
                    }
                }
            }
    }

    companion object {
        private const val ACTIVITY_LAUNCH_TIMEOUT_MILLIS = 15_000L
        private const val FIRST_CONTENT_TIMEOUT_MILLIS = 3_000L

        private val anyNode = SemanticsMatcher("any semantics node") { true }

        private val visibleContent =
            SemanticsMatcher("shows text, an icon description or the route loading state") { node ->
                val text = node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                val description = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                text.any { it.isNotBlank() } ||
                    description.any { it.isNotBlank() } ||
                    node.config.getOrNull(SemanticsProperties.TestTag) == ROUTE_LOADING_TAG
            }

        /**
         * Names each case after its class alone. The device runner puts the case name in a log file name, and a route
         * printed with all its arguments is longer than a file name may be, which ends the whole run.
         */
        @JvmStatic
        @Parameterized.Parameters(name = "{index}-{0}")
        fun destinations(): List<Array<Any>> = RouteSmokeCases.all.map { arrayOf<Any>(it::class.simpleName.orEmpty(), it) }
    }
}
