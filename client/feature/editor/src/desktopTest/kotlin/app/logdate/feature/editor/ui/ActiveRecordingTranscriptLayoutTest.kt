package app.logdate.feature.editor.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import app.logdate.client.media.audio.asSound
import app.logdate.feature.editor.ui.audio.ActiveRecordingDisplay
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ActiveRecordingTranscriptLayoutTest {
    @Test
    fun `failure collapses the transcript and promotes audio without losing captured text or controlling the take`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val failed = mutableStateOf(false)
            var restarts = 0
            var pauses = 0
            var finishes = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    ActiveRecordingDisplay(
                        List(40) { .5f }.asSound(),
                        42.seconds,
                        { restarts++ },
                        { pauses++ },
                        { finishes++ },
                        transcriptionText = "A memory worth keeping.",
                        transcriptionHasError = failed.value,
                    )
                }
            }
            val transcript = onNodeWithTag("recording_transcript_surface").getUnclippedBoundsInRoot()
            val waveform = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot()
            val transcriptHeight = transcript.bottom - transcript.top
            val waveformHeight = waveform.bottom - waveform.top
            assertTrue(transcriptHeight > waveformHeight * 3, "Healthy transcription is the main content")
            onNodeWithText("Pause").assertDoesNotExist()
            onNodeWithContentDescription("Pause").assertIsDisplayed()
            failed.value = true
            waitForIdle()
            val collapsed = onNodeWithTag("recording_transcript_surface").getUnclippedBoundsInRoot()
            val focusedWaveform = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot()
            assertTrue(collapsed.bottom - collapsed.top < transcriptHeight / 3, "Failure releases the transcript's space")
            assertTrue(focusedWaveform.bottom - focusedWaveform.top > waveformHeight * 3, "Audio takes the released space")
            onNodeWithText("A memory worth keeping.").assertDoesNotExist()
            onNodeWithContentDescription("Show transcript").performClick()
            onNodeWithText("A memory worth keeping.").assertIsDisplayed()
            onNodeWithContentDescription("Hide transcript").performClick()
            onNodeWithText("A memory worth keeping.").assertDoesNotExist()
            failed.value = false
            waitForIdle()
            onNodeWithText("A memory worth keeping.").assertIsDisplayed()
            onNodeWithContentDescription("Show transcript").assertDoesNotExist()
            val recovered = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot()
            assertEquals(waveformHeight, recovered.bottom - recovered.top)
            assertEquals(0, restarts)
            assertEquals(0, pauses)
            assertEquals(0, finishes)
            onNodeWithContentDescription("Pause").performClick()
            onNodeWithText("Finish").performClick()
            assertEquals(1, pauses)
            assertEquals(1, finishes)
        }

    @Test
    fun `failed transcription without captured text leaves a compact status and reachable transport`() =
        runSkikoComposeUiTest(size = Size(390f, 640f)) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    ActiveRecordingDisplay(
                        List(40) { .5f }.asSound(),
                        42.seconds,
                        {},
                        {},
                        {},
                        transcriptionHasError = true,
                    )
                }
            }
            onNodeWithContentDescription("Show transcript").assertDoesNotExist()
            onNodeWithText("Transcription failed. The audio is unaffected.").assertDoesNotExist()
            onNodeWithText("Recording").assertIsDisplayed()
            onNodeWithContentDescription("Pause").assertIsDisplayed()
            onNodeWithText("Finish").assertIsDisplayed()
            val transcript = onNodeWithTag("recording_transcript_surface").getUnclippedBoundsInRoot()
            val waveform = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot()
            assertTrue(waveform.bottom - waveform.top > (transcript.bottom - transcript.top) * 2)
        }

    @Test
    fun `the first words push the waveform down through every height between`() =
        runSkikoComposeUiTest(size = Size(390f, 640f)) {
            val words = mutableStateOf<String?>(null)
            mainClock.autoAdvance = false
            setContent {
                LogDateTheme(dynamicColor = false) {
                    ActiveRecordingDisplay(
                        List(40) { .5f }.asSound(),
                        42.seconds,
                        {},
                        {},
                        {},
                        transcriptionText = words.value,
                    )
                }
            }
            mainClock.advanceTimeBy(1_000)

            fun height() = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }
            val alone = height()
            assertTrue(alone > 640 / 2, "With no words the sound has most of the page, not $alone")

            words.value = "Listen to that."
            val heights =
                List(60) {
                    mainClock.advanceTimeByFrame()
                    height()
                }
            val travelled = alone - heights.last()
            assertTrue(travelled > alone / 2, "The words take most of the page")
            val steps = (listOf(alone) + heights).zipWithNext { before, after -> before - after }
            assertTrue(steps.max() < travelled * .4f, "No single frame moves the waveform most of the way: $steps")
        }

    @Test
    fun `scrolling back keeps the earlier words in place until someone jumps to the newest`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val words = mutableStateOf(List(30) { "Sentence number $it." }.joinToString("\n\n"))
            setContent {
                LogDateTheme(dynamicColor = false) {
                    ActiveRecordingDisplay(
                        List(40) { .5f }.asSound(),
                        42.seconds,
                        {},
                        {},
                        {},
                        transcriptionText = words.value,
                    )
                }
            }
            waitForIdle()
            onNodeWithText("Sentence number 29.").assertIsDisplayed()
            onNodeWithTag("jump_to_live_button").assertDoesNotExist()

            onNodeWithText("Sentence number 29.").performTouchInput { swipeDown(startY = centerY, endY = centerY + 300f) }
            waitForIdle()
            onNodeWithTag("jump_to_live_button").assertIsDisplayed()
            words.value += "\n\nThe newest sentence."
            waitForIdle()
            onNodeWithText("The newest sentence.").assertIsNotDisplayed()

            onNodeWithTag("jump_to_live_button").performClick()
            waitForIdle()
            onNodeWithText("The newest sentence.").assertIsDisplayed()
            onNodeWithTag("jump_to_live_button").assertDoesNotExist()
        }

    @Test
    fun `the quiet notice slides in, records on with one tap, and slides out`() =
        runSkikoComposeUiTest(size = Size(390f, 640f)) {
            val secondsLeft = mutableStateOf<Int?>(null)
            var kept = 0
            mainClock.autoAdvance = false
            setContent {
                LogDateTheme(dynamicColor = false) {
                    ActiveRecordingDisplay(
                        List(40) { .02f }.asSound(),
                        42.seconds,
                        {},
                        {},
                        {},
                        quietStopInSeconds = secondsLeft.value,
                        onKeepRecording = {
                            kept++
                            secondsLeft.value = null
                        },
                    )
                }
            }
            mainClock.advanceTimeBy(1_000)

            fun bottom() = onNodeWithTag("recording_waveform").getUnclippedBoundsInRoot().bottom.value

            fun frames() =
                List(60) {
                    mainClock.advanceTimeByFrame()
                    bottom()
                }
            val before = bottom()
            secondsLeft.value = 30
            val arriving = frames()
            val travelled = before - arriving.last()
            assertTrue(travelled > 48, "The notice has its own room above the buttons, not $travelled")
            val steps = (listOf(before) + arriving).zipWithNext { from, to -> from - to }
            assertTrue(steps.max() < travelled * .4f, "No single frame brings the notice in: $steps")

            onNodeWithText("Saves in 0:30").assertIsDisplayed()
            secondsLeft.value = 29
            frames()
            onNodeWithText("Saves in 0:29").assertIsDisplayed()
            onNodeWithText("Keep recording").performClick()
            assertEquals(before, frames().last())
            assertEquals(1, kept)
        }
}
