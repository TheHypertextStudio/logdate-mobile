package app.logdate.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.device.MediaDeviceKind
import app.logdate.client.media.device.systemControlledSelection
import app.logdate.feature.editor.ui.audio.expansion.ImmersiveAudioScreen
import app.logdate.ui.media.MediaDeviceSelectorTags
import app.logdate.ui.theme.LogDateTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class ImmersiveAudioOutputContrastTest {
    @Test
    fun outputLabelUsesThePlayersReadableForeground() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var expected = Color.Unspecified
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    expected = MaterialTheme.colorScheme.onPrimaryContainer
                    ImmersiveAudioScreen(
                        amplitudes = List(80) { SoundSample(.2f + (it % 11) / 14f) },
                        progress = .4f,
                        isPlaying = false,
                        daylightPeriod = DaylightPeriod.NIGHT,
                        durationMs = 73_000,
                        createdAt = Instant.parse("2026-10-13T05:29:00Z"),
                        outputSelection = systemControlledSelection(MediaDeviceKind.AUDIO_OUTPUT),
                    )
                }
            }
            val image = onNodeWithTag(MediaDeviceSelectorTags.chip("Audio output")).captureToImage()
            val pixels = image.toPixelMap()
            var legibleForegroundPixels = 0
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    val pixel = pixels[x, y]
                    if (abs(pixel.red - expected.red) < .02f &&
                        abs(pixel.green - expected.green) < .02f &&
                        abs(pixel.blue - expected.blue) < .02f
                    ) {
                        legibleForegroundPixels++
                    }
                }
            }
            assertTrue(legibleForegroundPixels > 20, "Output text and icon must use the player's readable foreground")
        }
}
