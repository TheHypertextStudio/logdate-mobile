package app.logdate.client.e2e

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.logdate.ui.audio.AudioPlaybackDisplayInfo
import app.logdate.ui.audio.AudioPlaybackState
import app.logdate.ui.audio.LocalAudioPlaybackState
import app.logdate.ui.audio.MiniAudioPlayer
import app.logdate.ui.theme.LogDateTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class MiniAudioPlayerE2ETest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val noteId = Uuid.parse("00000000-0000-0000-0000-000000009281")

    @Test
    fun `mini player pauses and stops and opens the recording`() {
        val used = mutableListOf<String>()
        composeRule.setContent {
            LogDateTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalAudioPlaybackState provides playbackState(used)) {
                    MiniAudioPlayer(onOpenFullPlayer = { used += "open $it" })
                }
            }
        }

        composeRule.onNodeWithText("Waves and birds").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("0:50").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause").assertHasClickAction().performClick()
        composeRule.onNodeWithContentDescription("Stop playback").assertHasClickAction().performClick()

        composeRule.runOnIdle { assertEquals(listOf("open $noteId", "pause", "stop"), used) }
    }

    private fun playbackState(used: MutableList<String>): AudioPlaybackState =
        AudioPlaybackState(
            currentlyPlayingId = noteId,
            currentUri = "content://logdate/audio/mini-player.m4a",
            isPlaying = true,
            progress = 0.42f,
            duration = 2.minutes,
            displayInfo = AudioPlaybackDisplayInfo(title = "Waves and birds", subtitle = "2:00"),
            pause = { used += "pause" },
            stop = { used += "stop" },
        )
}
