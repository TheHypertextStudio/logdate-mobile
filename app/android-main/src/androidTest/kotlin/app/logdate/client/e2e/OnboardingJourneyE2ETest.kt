package app.logdate.client.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.client.MainActivity
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.testing.launch.ActivityLaunchTestOverrides
import app.logdate.client.testing.onboarding.OnboardingTestFixture
import app.logdate.feature.onboarding.ui.CLOUD_ACCOUNT_SETUP_ROOT_TAG
import app.logdate.feature.onboarding.ui.MEMORIES_IMPORT_INFO_ROOT_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_BIRTHDAY_ROOT_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_OVERVIEW_CONTINUE_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_RECOMMENDATIONS_ROOT_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_START_FROM_BACKUP_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_START_GET_STARTED_TAG
import app.logdate.feature.onboarding.ui.ONBOARDING_START_ROOT_TAG
import app.logdate.feature.onboarding.ui.PERSONAL_INTRO_ROOT_TAG
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The first launch a new person sees, end to end in the app: the opening, the overview it turns
 * into, the first memory in the editor, and the setup steps that follow once that memory is saved
 * (`client/feature/onboarding/README.md`, "First launch").
 *
 * The opening deals its pieces with animations that do not end on their own, so the Compose clock
 * is driven by hand: every wait advances it in small steps instead of waiting for the screen to idle.
 */
@RunWith(AndroidJUnit4::class)
class OnboardingJourneyE2ETest {
    private val environment = OnboardingJourneyEnvironment()
    private val koinRule = OnboardingKoinModuleOverrideRule(environment.module)
    private val launchOverrideRule = OnboardingLaunchOverrideRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: RuleChain =
        RuleChain
            .outerRule(koinRule)
            .around(launchOverrideRule)
            .around(composeRule)
            .around(ComposeFailureEvidenceRule(composeRule))

    @Test
    fun `first launch goes from the opening to the first memory and then on to setup`() {
        awaitOpening()
        capture(ONBOARDING_START_ROOT_TAG, "fresh", "01_opening.png")

        composeRule.onNodeWithTag(ONBOARDING_START_GET_STARTED_TAG).performClick()
        awaitNode(hasTestTag(ONBOARDING_OVERVIEW_CONTINUE_TAG))
        capture(ONBOARDING_START_ROOT_TAG, "fresh", "02_overview.png")

        composeRule.onNodeWithTag(ONBOARDING_OVERVIEW_CONTINUE_TAG).performClick()
        awaitNode(hasContentDescription(WRITE))
        // The first memory can start from a photo as well as from words.
        awaitNode(hasContentDescription(PHOTOS))
        assertRetiredStepsAreGone()

        // The opening is gone, and the editor settles on its own like everywhere else in the app,
        // so the clock runs by itself again from here, as it does in the other editor journeys.
        composeRule.mainClock.autoAdvance = true
        // The capture tools ignore taps until their entrance settles, and say so by being disabled.
        waitFor(hasContentDescription(WRITE) and isEnabled())
        composeRule.onNode(hasContentDescription(WRITE)).performClick()
        waitFor(hasTestTag(EDITOR_TEXT_INPUT))
        composeRule.onNodeWithTag(EDITOR_TEXT_INPUT).performTextInput(FIRST_MEMORY)
        composeRule.onNode(hasContentDescription(SAVE_ENTRY)).performClick()

        // Saving the first memory continues into setup; onboarding finishes at the end of it.
        waitFor(hasTestTag(ONBOARDING_RECOMMENDATIONS_ROOT_TAG), timeoutMillis = 15_000)
        assertRetiredStepsAreGone()
        assertFalse(
            environment.userStateRepository.current.value.isOnboarded,
            "Saving the first memory must not skip the rest of setup",
        )
        val saved = runBlocking { environment.journalNotesRepository.allNotesObserved.first() }
        assertTrue(
            saved.any { it is JournalNote.Text && it.content == FIRST_MEMORY },
            "The first memory was not saved: $saved",
        )
    }

    @Test
    fun `the overview survives recreation and Back returns to the opening`() {
        awaitOpening()
        composeRule.onNodeWithTag(ONBOARDING_START_GET_STARTED_TAG).performClick()
        awaitNode(hasTestTag(ONBOARDING_OVERVIEW_CONTINUE_TAG))

        composeRule.activityRule.scenario.recreate()
        awaitNode(hasTestTag(ONBOARDING_OVERVIEW_CONTINUE_TAG))
        capture(ONBOARDING_START_ROOT_TAG, "recreation", "01_overview_after_recreate.png")

        composeRule.onNodeWithTag(OVERVIEW_BACK).performClick()
        awaitNode(hasTestTag(ONBOARDING_START_GET_STARTED_TAG))
        awaitNode(hasTestTag(ONBOARDING_START_FROM_BACKUP_TAG))
    }

    @Test
    fun `I already have an account opens passkey sign in`() {
        awaitOpening()
        composeRule.onNodeWithTag(ONBOARDING_START_FROM_BACKUP_TAG).performClick()
        awaitNode(hasText(SIGN_IN_WITH_PASSKEY))
        assertRetiredStepsAreGone()
    }

    private fun awaitOpening() {
        composeRule.mainClock.autoAdvance = false
        awaitNode(hasTestTag(ONBOARDING_START_ROOT_TAG), timeoutMillis = 15_000)
        awaitNode(hasTestTag(ONBOARDING_START_GET_STARTED_TAG))
        // Let the pieces land, so a tap on an action is not a tap on a piece in flight.
        composeRule.mainClock.advanceTimeBy(3_200)
    }

    private fun awaitNode(
        matcher: SemanticsMatcher,
        timeoutMillis: Long = 5_000,
    ) {
        // The wait has to give the app [timeoutMillis] on both clocks. Each step reads the whole
        // semantics tree, which a slow emulator can take hundreds of milliseconds to do, so a wall
        // clock limit alone can end after the screen's own clock has moved a fraction of that.
        val started = System.currentTimeMillis()
        var advanced = 0L
        while (!hasNode(matcher)) {
            val waited = System.currentTimeMillis() - started
            check((waited < timeoutMillis || advanced < timeoutMillis) && waited < timeoutMillis * WALL_CLOCK_ALLOWANCE) {
                "Nothing on screen matched ${matcher.description} within $timeoutMillis ms (waited $waited ms, advanced $advanced ms)"
            }
            composeRule.mainClock.advanceTimeBy(FRAME_STEP_MILLIS)
            advanced += FRAME_STEP_MILLIS
            Thread.sleep(FRAME_STEP_MILLIS)
        }
    }

    /** Waits with the clock running by itself. */
    private fun waitFor(
        matcher: SemanticsMatcher,
        timeoutMillis: Long = 10_000,
    ) {
        composeRule.waitUntil(timeoutMillis) { hasNode(matcher) }
    }

    private fun hasNode(matcher: SemanticsMatcher): Boolean =
        composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() ||
            composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    /** The setup steps first launch used to walk through are no longer part of it. */
    private fun assertRetiredStepsAreGone() {
        listOf(
            PERSONAL_INTRO_ROOT_TAG,
            MEMORIES_IMPORT_INFO_ROOT_TAG,
            CLOUD_ACCOUNT_SETUP_ROOT_TAG,
            ONBOARDING_BIRTHDAY_ROOT_TAG,
        ).forEach { tag -> check(!hasNode(hasTestTag(tag))) { "First launch showed the retired step $tag" } }
    }

    private fun capture(
        rootTag: String,
        testName: String,
        fileName: String,
    ) {
        composeRule.onNodeWithTag(rootTag).captureStepScreenshot(composeRule, testName, fileName)
    }

    private companion object {
        const val FRAME_STEP_MILLIS = 50L
        const val WALL_CLOCK_ALLOWANCE = 6
        const val OVERVIEW_BACK = "onboarding_overview_back"
        const val EDITOR_TEXT_INPUT = "editor_text_input"
        const val FIRST_MEMORY = "Evening walk along the water."

        // The words a person reads. A change to the copy has to be made here too.
        const val WRITE = "Write"
        const val PHOTOS = "Photos"
        const val SAVE_ENTRY = "Save entry"
        const val SIGN_IN_WITH_PASSKEY = "Sign in with passkey"
    }
}

/**
 * A [TestRule] that overrides the activity launch configuration to use a specific
 * onboarding fixture during tests.
 */
internal class OnboardingLaunchOverrideRule : TestRule {
    override fun apply(
        base: Statement,
        description: Description,
    ): Statement =
        object : Statement() {
            override fun evaluate() {
                ActivityLaunchTestOverrides.onboardingFixture = OnboardingTestFixture.FRESH_ONBOARDING
                try {
                    base.evaluate()
                } finally {
                    ActivityLaunchTestOverrides.clear()
                }
            }
        }
}
