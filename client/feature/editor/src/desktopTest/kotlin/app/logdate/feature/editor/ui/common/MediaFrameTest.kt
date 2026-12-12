package app.logdate.feature.editor.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Visual media has exactly two modes, and each puts its caption in one place. */
@OptIn(ExperimentalTestApi::class)
class MediaFrameTest {
    @Test
    fun `edge to edge lays the caption over the bottom of the picture`() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            setContent { Frame(PhotoPresentation.EdgeToEdge) }
            val media = onNodeWithTag(MediaFrameDefaults.MEDIA_TAG).getBoundsInRoot()
            val caption = onNodeWithText(CAPTION).getBoundsInRoot()
            assertEquals(400.dp, media.right - media.left, "edge to edge fills the width")
            assertTrue(
                caption.top >= media.top && caption.bottom <= media.bottom,
                "caption $caption must lie on the picture $media",
            )
            assertTrue(media.bottom - caption.bottom <= 24.dp, "caption $caption must sit at the bottom edge of $media")
        }

    @Test
    fun `framed puts the caption on the paper under the picture`() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            setContent { Frame(PhotoPresentation.Framed) }
            val paper = onNodeWithTag(MediaFrameDefaults.FRAMED_TAG).getBoundsInRoot()
            val media = onNodeWithTag(MediaFrameDefaults.MEDIA_TAG).getBoundsInRoot()
            val caption = onNodeWithText(CAPTION).getBoundsInRoot()
            assertTrue(
                media.left - paper.left >= 11.dp && paper.right - media.right >= 11.dp,
                "paper $paper borders the picture $media",
            )
            assertTrue(caption.top >= media.bottom, "caption $caption must sit under the picture $media")
            assertTrue(
                caption.bottom <= paper.bottom && caption.left >= paper.left,
                "caption $caption must stay on the paper $paper",
            )
        }

    @Test
    fun `both modes fit a short space without losing the picture's shape`() =
        runDesktopComposeUiTest(width = 800, height = 400) {
            val mode = mutableStateOf(PhotoPresentation.EdgeToEdge)
            setContent { Frame(mode.value) }
            for (presentation in PhotoPresentation.entries) {
                runOnIdle { mode.value = presentation }
                waitForIdle()
                val media = onNodeWithTag(MediaFrameDefaults.MEDIA_TAG).getBoundsInRoot()
                val root = onNodeWithTag(ROOT).getBoundsInRoot()
                assertTrue(
                    media.bottom <= root.bottom && media.top >= root.top,
                    "$presentation picture $media must fit $root",
                )
                val ratio = (media.right - media.left) / (media.bottom - media.top)
                assertTrue(abs(ratio - 1.5f) < 0.02f, "$presentation keeps 3:2, got $ratio")
            }
        }

    @Suppress("ktlint:standard:function-naming")
    @Composable
    private fun Frame(presentation: PhotoPresentation) {
        MaterialTheme {
            Box(Modifier.fillMaxSize().testTag(ROOT)) {
                MediaFrame(
                    presentation = presentation,
                    aspectRatio = 1.5f,
                    caption = { color -> Text(CAPTION, color = color) },
                    modifier = Modifier.fillMaxSize(),
                ) { Box(Modifier.size(1.dp)) }
            }
        }
    }

    private companion object {
        const val CAPTION = "Saturday at the lake"
        const val ROOT = "frame_root"
    }
}
