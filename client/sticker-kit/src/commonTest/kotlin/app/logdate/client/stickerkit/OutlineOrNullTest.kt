package app.logdate.client.stickerkit

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.logdate.client.stickerkit.contour.OutlineCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OutlineOrNullTest {
    @Test
    fun `an outline is computed for artwork that can be read`() =
        runTest {
            val outline = outlineOrNull(StubBitmap { buffer -> buffer.fill(OPAQUE_BLACK) }, "readable", 4, OutlineCache())

            assertNotNull(outline)
        }

    @Test
    fun `a failure to compute gives no outline so the placeholder stays`() =
        runTest {
            assertNull(outlineOrNull(StubBitmap { throw IllegalStateException("hardware bitmap") }, "unreadable", 4, OutlineCache()))
        }

    @Test
    fun `cancellation is rethrown instead of leaving the placeholder up`() =
        runTest {
            assertFailsWith<CancellationException> {
                outlineOrNull(StubBitmap { throw CancellationException("scrolled away") }, "cancelled", 4, OutlineCache())
            }
        }

    private class StubBitmap(
        private val fill: (IntArray) -> Unit,
    ) : ImageBitmap {
        override val width: Int = SIDE
        override val height: Int = SIDE
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha: Boolean = true

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = fill(buffer)

        override fun prepareToDraw() = Unit
    }

    private companion object {
        const val SIDE = 32
        const val OPAQUE_BLACK = 0xFF000000.toInt()
    }
}
