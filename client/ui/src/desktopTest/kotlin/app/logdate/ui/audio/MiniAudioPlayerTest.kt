package app.logdate.ui.audio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.workspace.WorkspaceDestination
import app.logdate.ui.workspace.WorkspaceScaffold
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class MiniAudioPlayerTest {
    private val noteId = Uuid.parse("0194b1c0-0000-7000-8000-000000000001")
    private val opened = mutableListOf<Uuid>()
    private var playback: AudioPlaybackState by mutableStateOf(
        AudioPlaybackState(
            currentlyPlayingId = noteId,
            currentUri = "beach.m4a",
            isPlaying = true,
            progress = .25f,
            duration = 2.minutes,
            displayInfo = AudioPlaybackDisplayInfo("Waves and birds", "2:00"),
            stop = { playback = AudioPlaybackState(inView = playback.inView) },
        ),
    )

    @Test
    fun `it takes over when the playing card scrolls away and leaves when the card is back`() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            showHome()
            waitForIdle()
            onNodeWithTag("mini-audio-player").assertDoesNotExist()

            onNodeWithTag("list").performScrollToIndex(30)
            waitForIdle()
            onNodeWithText("Waves and birds").assertIsDisplayed()
            onNodeWithText("0:30").assertIsDisplayed()

            onNodeWithTag("mini-audio-player").performClick()
            assertEquals(listOf(noteId), opened)

            onNodeWithTag("list").performScrollToIndex(0)
            waitForIdle()
            onNodeWithTag("mini-audio-player").assertDoesNotExist()
        }

    @Test
    fun `it leaves when the recording is stopped or ends`() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            showHome(cardId = null)
            waitForIdle()
            onNodeWithContentDescription("Stop playback").performClick()
            waitForIdle()
            onNodeWithTag("mini-audio-player").assertDoesNotExist()

            playback = playback.copy(currentlyPlayingId = noteId, currentUri = "beach.m4a", isPlaying = true, progress = .9f)
            waitForIdle()
            onNodeWithTag("mini-audio-player").assertIsDisplayed()
            playback = playback.copy(isPlaying = false, progress = 1f)
            waitForIdle()
            onNodeWithTag("mini-audio-player").assertDoesNotExist()
        }

    @Test
    fun `the content gives it room without a jump`() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            playback = playback.copy(currentlyPlayingId = null)
            showHome(cardId = null)
            mainClock.advanceTimeBy(1_000)
            mainClock.autoAdvance = false

            fun bottom() = onNodeWithTag("list").getBoundsInRoot().bottom.value
            val before = bottom()
            playback = playback.copy(currentlyPlayingId = noteId)
            val bottoms =
                List(60) {
                    mainClock.advanceTimeByFrame()
                    bottom()
                }
            val travelled = before - bottoms.last()
            assertTrue(travelled >= 64f, "The player sits under the content, not over it: $travelled")
            val steps = (listOf(before) + bottoms).zipWithNext { from, to -> from - to }
            assertTrue(steps.max() < travelled * .4f, "No single frame brings the player in: $steps")
        }

    private fun ComposeUiTest.showHome(cardId: Uuid? = noteId) =
        setContent {
            LogDateTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalAudioPlaybackState provides playback) {
                    WorkspaceScaffold(
                        destinations = listOf(WorkspaceDestination("day", "Timeline", Icons.Default.Home)),
                        selectedKey = "day",
                        onSelect = {},
                        dock = { MiniAudioPlayer(onOpenFullPlayer = { opened += it }) },
                    ) {
                        LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                            item { Box(Modifier.playsInView(cardId).fillMaxWidth().height(160.dp)) { Text("Card") } }
                            items((1..60).toList()) { Text("Row $it", Modifier.height(48.dp)) }
                        }
                    }
                }
            }
        }
}
