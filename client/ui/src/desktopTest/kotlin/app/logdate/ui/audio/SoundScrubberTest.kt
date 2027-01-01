package app.logdate.ui.audio

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import app.logdate.ui.audio.expansion.AudioNoteCard
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SoundScrubberTest {
    private val voice = List(120) { SoundSample((it % 10) / 10f) }

    private fun positionAfterTapNearLeftEdge(
        direction: LayoutDirection,
        durationMs: Long = 60_000,
    ): Float? {
        var seeked: Float? = null
        runDesktopComposeUiTest(width = 400, height = 200) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        SoundScrubber(voice, .5f, durationMs, { seeked = it }, Modifier.testTag("voice").fillMaxWidth().height(72.dp))
                    }
                }
            }
            onNodeWithTag("voice").performTouchInput { click(Offset(width * .1f, height / 2f)) }
            waitForIdle()
        }
        return seeked
    }

    @Test
    fun `a tap moves to that point in the recording`() {
        assertTrue(checkNotNull(positionAfterTapNearLeftEdge(LayoutDirection.Ltr)) < .2f)
    }

    @Test
    fun `right to left layouts start at the right`() {
        assertTrue(checkNotNull(positionAfterTapNearLeftEdge(LayoutDirection.Rtl)) > .8f)
    }

    @Test
    fun `a recording with no length can not be moved through`() {
        assertEquals(null, positionAfterTapNearLeftEdge(LayoutDirection.Ltr, durationMs = 0))
    }

    @Test
    fun `screen readers can move through an open card but not a resting one`() =
        runDesktopComposeUiTest(width = 400, height = 400) {
            var seeked: Float? = null
            var expanded by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    AudioNoteCard(voice, .5f, false, 60_000, expanded = expanded, onSeek = { seeked = it })
                }
            }
            val scrubber = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
            onNode(scrubber).assertDoesNotExist()
            onNodeWithText("1:00").assertExists()
            onNodeWithText("0:30").assertDoesNotExist()

            expanded = true
            waitForIdle()

            onNodeWithText("0:30").assertExists()
            onNode(scrubber).performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
            waitForIdle()
            assertEquals(.25f, checkNotNull(seeked), .01f)
        }
}
