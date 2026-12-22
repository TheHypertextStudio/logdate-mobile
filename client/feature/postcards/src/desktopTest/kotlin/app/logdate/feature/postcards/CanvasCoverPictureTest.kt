package app.logdate.feature.postcards

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.ui.CanvasCoverPicture
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class CanvasCoverPictureTest {
    @Test
    fun `it looks the same on a device that reads from right to left`() {
        val leftToRight = draw(LayoutDirection.Ltr)

        assertTrue(leftToRight.toSet().size > 1, "The words are missing")
        assertContentEquals(leftToRight, draw(LayoutDirection.Rtl))
    }

    private fun draw(direction: LayoutDirection): IntArray {
        var pixels = IntArray(0)
        runDesktopComposeUiTest(width = SIDE, height = SIDE) {
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    CanvasCoverPicture(cover, Modifier.size(SIDE.dp))
                }
            }
            waitForIdle()
            pixels = onRoot().captureToImage().toPixelMap().buffer
        }
        return pixels
    }

    private val cover =
        Instant.parse("2026-12-20T12:00:00Z").let { now ->
            CanvasCover(
                PostcardDocument(
                    id = Uuid.random(),
                    title = "",
                    createdAt = now,
                    modifiedAt = now,
                    frame = CanvasFrame.carousel(CanvasSize.SQUARE),
                    elements =
                        listOf(
                            CanvasElement.Text(
                                id = Uuid.random(),
                                content = "A week of long walks\nby the sea",
                                fontFamily = "",
                                color = "#000000",
                                fontSize = 30f,
                                transform = ElementTransform(x = 20f, y = 20f),
                            ),
                        ),
                ),
                stickerUris = emptyMap(),
            )
        }

    private companion object {
        const val SIDE = 300
    }
}
