package app.logdate.ui.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PlayerControlsTest {
    private lateinit var controls: AutoHidingControls

    @Test fun positionIsSpokenAsTimeNotAFraction() =
        runDesktopComposeUiTest {
            setContent { LogDateTheme { PlaybackSlider(progress = 0.5f, durationMs = 138_000, onSeek = {}) } }

            onNodeWithContentDescription("Playback position").assertState("1 minute 9 seconds of 2 minutes 18 seconds")
        }

    @Test fun oneSecondAndWholeMinutesReadNaturally() =
        runDesktopComposeUiTest {
            setContent { LogDateTheme { PlaybackSlider(progress = 1f / 60, durationMs = 60_000, onSeek = {}) } }

            onNodeWithContentDescription("Playback position").assertState("1 second of 1 minute")
        }

    @Test fun aDraggableWaveformCanBeMovedWithoutDragging() =
        runDesktopComposeUiTest {
            var position = 0.25f
            setContent { LogDateTheme { Box(Modifier.size(100.dp).seekable(position, 60_000) { position = it }) } }

            onNodeWithContentDescription("Playback position")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.25f, 0f..1f)))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }

            assertEquals(0.75f, position)
        }

    @Test fun controlsHideWhilePlayingAndComeBackAsANamedButton() =
        runDesktopComposeUiTest {
            setPlayer(isPlaying = true)
            assertTrue(controls.visible)

            mainClock.advanceTimeBy(4_500)
            waitForIdle()
            assertFalse(controls.visible)

            onNodeWithTag(PLAYER)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assert(SemanticsMatcher("offers to show controls") { it.config[SemanticsActions.OnClick].label == "Show controls" })
                .performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            assertTrue(controls.visible)
        }

    @Test fun aTapOnThePictureHidesTheControls() =
        runDesktopComposeUiTest {
            setPlayer(isPlaying = false)

            onNodeWithTag(PLAYER).performTouchInput { click() }
            waitForIdle()

            assertFalse(controls.visible)
        }

    @Test fun controlsStayWhilePaused() =
        runDesktopComposeUiTest {
            setPlayer(isPlaying = false)
            mainClock.advanceTimeBy(60_000)
            waitForIdle()
            assertTrue(controls.visible)
        }

    @Test fun controlsWaitAsLongAsThePhoneAsksFor() =
        runDesktopComposeUiTest {
            setPlayer(isPlaying = true, recommendedWait = 30_000)
            mainClock.advanceTimeBy(20_000)
            waitForIdle()
            assertTrue(controls.visible)

            mainClock.advanceTimeBy(11_000)
            waitForIdle()
            assertFalse(controls.visible)
        }

    private fun ComposeUiTest.setPlayer(
        isPlaying: Boolean,
        recommendedWait: Long? = null,
    ) = setContent {
        val manager = recommendedWait?.let(::FixedWait) ?: LocalAccessibilityManager.current
        CompositionLocalProvider(LocalAccessibilityManager provides manager) {
            LogDateTheme {
                controls = rememberAutoHidingControls(isPlaying)
                Box(Modifier.size(200.dp).testTag(PLAYER).togglesControls(controls)) { Text("Picture") }
            }
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertState(state: String) =
        assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))

    private class FixedWait(
        private val waitMs: Long,
    ) : AccessibilityManager {
        override fun calculateRecommendedTimeoutMillis(
            originalTimeoutMillis: Long,
            containsIcons: Boolean,
            containsText: Boolean,
            containsControls: Boolean,
        ): Long = waitMs
    }

    private companion object {
        const val PLAYER = "player"
    }
}
