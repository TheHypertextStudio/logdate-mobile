package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CutoutComposerTest {
    @Test
    fun `an empty mask gives no cutout`() {
        assertNull(CutoutComposer.compose(solid(10, 10, RED), AlphaMask.empty(10, 10), maxLongEdgePx = 1024))
    }

    @Test
    fun `trims to the visible pixels plus padding`() {
        val mask = maskOf(10, 10) { x, y -> if (x in 4..5 && y in 4..5) 255 else 0 }

        val cutout = assertNotNull(CutoutComposer.compose(solid(10, 10, RED), mask, maxLongEdgePx = 1024))

        assertEquals(6, cutout.raster.width)
        assertEquals(6, cutout.raster.height)
        assertContentEquals(RED, cutout.raster.pixelAt(2, 2))
        assertContentEquals(TRANSPARENT, cutout.raster.pixelAt(0, 0))
        assertEquals(6, cutout.mask.width)
        assertEquals(255, cutout.mask[2, 2])
        assertEquals(0, cutout.mask[1, 1])
    }

    @Test
    fun `padding stops at the image edge`() {
        val mask = maskOf(10, 10) { x, y -> if (x == 0 && y == 0) 255 else 0 }

        val cutout = assertNotNull(CutoutComposer.compose(solid(10, 10, RED), mask, maxLongEdgePx = 1024))

        assertEquals(3, cutout.raster.width)
        assertEquals(3, cutout.raster.height)
    }

    @Test
    fun `partial alpha scales every premultiplied channel`() {
        val mask = maskOf(10, 10) { x, y -> if (x == 5 && y == 5) 128 else 0 }

        val cutout = assertNotNull(CutoutComposer.compose(solid(10, 10, RED), mask, maxLongEdgePx = 1024))

        assertContentEquals(bytesOf(128, 0, 0, 128), cutout.raster.pixelAt(2, 2))
        assertEquals(128, cutout.mask[2, 2])
    }

    @Test
    fun `faint feathered pixels survive the trim`() {
        val mask = maskOf(10, 10) { x, y -> if (x == 1 && y == 1) 3 else 0 }

        assertNotNull(CutoutComposer.compose(solid(10, 10, RED), mask, maxLongEdgePx = 1024))
    }

    @Test
    fun `downscales so the long edge fits`() {
        val cutout =
            assertNotNull(CutoutComposer.compose(solid(40, 20, RED), maskOf(40, 20) { _, _ -> 255 }, maxLongEdgePx = 10))

        assertEquals(10, cutout.raster.width)
        assertEquals(5, cutout.raster.height)
        assertContentEquals(RED, cutout.raster.pixelAt(9, 4))
        assertEquals(10, cutout.mask.width)
        assertTrue(cutout.mask.alpha.all { (it.toInt() and 0xFF) == 255 })
    }

    @Test
    fun `a soft edge stays premultiplied after downscaling`() {
        val source = solid(40, 20, bytesOf(255, 200, 100, 255))
        val mask = maskOf(40, 20) { x, _ -> x * 255 / 39 }

        val cutout = assertNotNull(CutoutComposer.compose(source, mask, maxLongEdgePx = 10))

        assertEquals(10, cutout.raster.width)
        for (y in 0 until cutout.raster.height) {
            for (x in 0 until cutout.raster.width) {
                val pixel = cutout.raster.pixelAt(x, y).map { it.toInt() and 0xFF }
                assertEquals(pixel[3], pixel[0], "Pixel $x,$y red at full source red must equal its alpha: $pixel")
                assertTrue(pixel.take(3).all { it <= pixel[3] }, "Pixel $x,$y is not premultiplied: $pixel")
                assertEquals(cutout.mask[x, y], pixel[3], "Pixel $x,$y alpha differs from the mask")
            }
        }
    }

    @Test
    fun `a source with alpha below opaque composes with the mask`() {
        val halfRed = solid(10, 10, bytesOf(128, 0, 0, 128))
        val opaque = maskOf(10, 10) { x, y -> if (x == 5 && y == 5) 255 else 0 }
        val half = maskOf(10, 10) { x, y -> if (x == 5 && y == 5) 128 else 0 }

        val kept = assertNotNull(CutoutComposer.compose(halfRed, opaque, maxLongEdgePx = 1024))
        val scaled = assertNotNull(CutoutComposer.compose(halfRed, half, maxLongEdgePx = 1024))

        assertContentEquals(bytesOf(128, 0, 0, 128), kept.raster.pixelAt(2, 2))
        assertEquals(255, kept.mask[2, 2])
        assertContentEquals(bytesOf(64, 0, 0, 64), scaled.raster.pixelAt(2, 2))
        assertEquals(128, scaled.mask[2, 2])
    }

    @Test
    fun `an opaque photo takes its alpha from the mask`() {
        val mask = maskOf(8, 8) { x, y -> x * 32 + y }

        val cutout = assertNotNull(CutoutComposer.compose(solid(8, 8, bytesOf(10, 200, 90, 255)), mask, maxLongEdgePx = 1024))

        assertEquals(8, cutout.raster.width)
        assertEquals(8, cutout.raster.height)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                assertEquals(mask[x, y], cutout.raster.pixelAt(x, y)[3].toInt() and 0xFF, "Pixel $x,$y")
            }
        }
    }

    @Test
    fun `area averaging blends neighbouring pixels`() {
        val source = bytesOf(0, 255, 0, 255, 0, 255, 0, 255)

        val scaled = boxDownscale(source, sourceWidth = 4, sourceHeight = 2, target = PixelSize(2, 1), channels = 1)

        assertContentEquals(bytesOf(128, 128), scaled)
    }

    @Test
    fun `fits the long edge without enlarging`() {
        assertEquals(PixelSize(1024, 768), fitLongEdge(1200, 900, 1024))
        assertEquals(PixelSize(1536, 1152), fitLongEdge(4000, 3000, 1536))
        assertEquals(PixelSize(500, 300), fitLongEdge(500, 300, 1024))
        assertEquals(PixelSize(1000, 2), fitLongEdge(2000, 3, 1000))
    }

    @Test
    fun `rejects a long edge that is not positive`() {
        val source = solid(10, 10, RED)

        assertFailsWith<IllegalArgumentException> { CutoutComposer.compose(source, maskOf(10, 10) { _, _ -> 255 }, maxLongEdgePx = 0) }
        assertFailsWith<IllegalArgumentException> { CutoutComposer.compose(source, maskOf(10, 10) { _, _ -> 255 }, maxLongEdgePx = -1) }
        assertFailsWith<IllegalArgumentException> { CutoutComposer.compose(source, AlphaMask.empty(10, 10), maxLongEdgePx = 0) }
    }

    @Test
    fun `rejects a mask of another size`() {
        assertFailsWith<IllegalArgumentException> {
            CutoutComposer.compose(solid(10, 10, RED), AlphaMask.empty(5, 5), maxLongEdgePx = 1024)
        }
    }
}

private val RED = bytesOf(255, 0, 0, 255)
private val TRANSPARENT = bytesOf(0, 0, 0, 0)

private fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

private fun solid(
    width: Int,
    height: Int,
    pixel: ByteArray,
): RgbaRaster = RgbaRaster(width, height, ByteArray(width * height * 4) { pixel[it % 4] })

private fun maskOf(
    width: Int,
    height: Int,
    alphaAt: (x: Int, y: Int) -> Int,
): AlphaMask = AlphaMask(width, height, ByteArray(width * height) { alphaAt(it % width, it / width).toByte() })

private fun RgbaRaster.pixelAt(
    x: Int,
    y: Int,
): ByteArray {
    val offset = (y * width + x) * 4
    return pixels.copyOfRange(offset, offset + 4)
}
