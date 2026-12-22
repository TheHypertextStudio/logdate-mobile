package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.media.video.SpokenCaption
import app.logdate.client.media.video.VideoCaptionState
import app.logdate.feature.editor.ui.handwriting.samplePhotoUri
import app.logdate.ui.media.rememberAutoHidingControls
import app.logdate.ui.theme.LogDateTheme
import coil3.compose.AsyncImage
import org.jetbrains.skia.Image
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SpokenCaptionsTest {
    private val spoken = VideoCaptionState.Ready(listOf(SpokenCaption(WORDS, 1_000, 4_000)))

    @Test
    fun `words show while they are spoken`() =
        runDesktopComposeUiTest(width = 400, height = 225) {
            var position by mutableStateOf(0L)
            setContent { LogDateTheme(dynamicColor = false) { SpokenCaptions(spoken, position, onRetry = {}) } }
            onNodeWithText(WORDS).assertDoesNotExist()

            position = 2_000
            waitForIdle()
            onNodeWithText(WORDS).assertExists()

            position = 5_000
            waitForIdle()
            onNodeWithText(WORDS).assertDoesNotExist()
        }

    @Test
    fun `a failure can be tried again from the message`() =
        runDesktopComposeUiTest(width = 400, height = 225) {
            var retries = 0
            setContent { LogDateTheme(dynamicColor = false) { SpokenCaptions(VideoCaptionState.Failed, 0, onRetry = { retries++ }) } }

            onNode(hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()

            assertEquals(1, retries)
        }

    @Test
    fun `spoken words stay above the caption written on the clip`() =
        runDesktopComposeUiTest(width = 400, height = 225) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CaptionedPlayer(
                        player = { SpokenCaptions(spoken, 2_000, onRetry = {}, modifier = Modifier.fillMaxWidth()) },
                        caption = { Box(Modifier.fillMaxWidth().height(60.dp)) },
                    )
                }
            }
            waitForIdle()

            assertTrue(onNodeWithText(WORDS).getBoundsInRoot().bottom <= 165.dp)
        }

    @Test
    fun `the player turns captions on and off and keeps the words clear of its slider`() =
        runDesktopComposeUiTest(width = 400, height = 225) {
            var shown by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                        AsyncImage(samplePhotoUri(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        VideoControls(
                            controls = rememberAutoHidingControls(isPlaying = false),
                            isPlaying = false,
                            isMuted = false,
                            positionMs = 2_000,
                            durationMs = 9_000,
                            onPlayPause = {},
                            onSeek = {},
                            onMutedChange = {},
                            captionsShown = shown,
                            onCaptionsShownChange = { shown = it },
                        )
                        SpokenCaptions(if (shown) spoken else VideoCaptionState.Off, 2_000, onRetry = {})
                    }
                }
            }
            val button = onNodeWithContentDescription("Captions for speech")
            button
                .assertIsOff()
                .assertTouchWidthIsEqualTo(48.dp)
                .assertTouchHeightIsEqualTo(48.dp)
                .performClick()
            waitForIdle()

            button.assertIsOn()
            val words = onNodeWithText(WORDS).getBoundsInRoot()
            assertTrue(words.top >= button.getBoundsInRoot().bottom, "$words")
            Thread.sleep(IMAGE_LOAD_MS)
            waitForIdle()
            File("build/reports/video-captions/on.png").apply {
                parentFile.mkdirs()
                writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
            }
        }

    private companion object {
        const val WORDS = "Stay there, don't move. Good boy! Okay, I got it."
        const val IMAGE_LOAD_MS = 1_200L
    }
}
