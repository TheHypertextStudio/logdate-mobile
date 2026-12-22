package app.logdate.client.stickerkit

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageBitmapReadTest {
    @Test
    fun `the alpha channel is read with one call for the whole bitmap`() {
        val bitmap = RecordingBitmap(width = 5, height = 4) { x, y -> (y * 5 + x) * 10 }

        val mask = bitmap.toAlphaMask()

        assertEquals(listOf(Read(startX = 0, startY = 0, width = 5, height = 4)), bitmap.reads)
        for (y in 0 until 4) {
            for (x in 0 until 5) assertEquals((y * 5 + x) * 10, mask[x, y], "alpha at $x $y")
        }
    }

    @Test
    fun `an empty bitmap reads nothing`() {
        val bitmap = RecordingBitmap(width = 0, height = 3) { _, _ -> 255 }

        val mask = bitmap.toAlphaMask()

        assertEquals(0, bitmap.reads.size)
        assertEquals(0, mask.width)
        assertEquals(3, mask.height)
    }

    private data class Read(
        val startX: Int,
        val startY: Int,
        val width: Int,
        val height: Int,
    )

    private class RecordingBitmap(
        override val width: Int,
        override val height: Int,
        private val alphaAt: (x: Int, y: Int) -> Int,
    ) : ImageBitmap {
        val reads = mutableListOf<Read>()

        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha: Boolean = true
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) {
            reads.add(Read(startX, startY, width, height))
            for (row in 0 until height) {
                for (column in 0 until width) {
                    val alpha = alphaAt(startX + column, startY + row)
                    buffer[bufferOffset + row * stride + column] = (alpha shl ALPHA_SHIFT) or COLOR
                }
            }
        }

        override fun prepareToDraw() = Unit
    }

    private companion object {
        const val ALPHA_SHIFT = 24
        const val COLOR = 0x00336699
    }
}
