package app.logdate.feature.stickers.maker

import app.logdate.client.stickerkit.AlphaMask
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

class MaskPngDecodeTest {
    @Test
    fun `a standard decoder reads back every mask value`() {
        val width = 37
        val height = 23
        val alpha =
            ByteArray(width * height) { index ->
                val x = index % width
                val y = index / width
                when {
                    x in 5..20 && y in 3..15 -> 255
                    x > 30 -> (x * 7 + y * 13) % 256
                    else -> 0
                }.toByte()
            }

        assertDecodesTo(AlphaMask(width, height, alpha))
    }

    @Test
    fun `runs longer than one deflate match decode correctly`() {
        val alpha = ByteArray(1000 * 2) { 255.toByte() }
        alpha[1500] = 0

        assertDecodesTo(AlphaMask(1000, 2, alpha))
    }

    @Test
    fun `a single pixel mask decodes`() {
        assertDecodesTo(AlphaMask(1, 1, byteArrayOf(128.toByte())))
    }

    private fun assertDecodesTo(mask: AlphaMask) {
        val image = ImageIO.read(ByteArrayInputStream(MaskPng.encode(mask)))

        assertEquals(mask.width, image.width)
        assertEquals(mask.height, image.height)
        for (y in 0 until mask.height) {
            for (x in 0 until mask.width) {
                assertEquals(mask[x, y], image.raster.getSample(x, y, 0), "pixel ($x, $y)")
            }
        }
    }
}
