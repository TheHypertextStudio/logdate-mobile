package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import app.logdate.client.stickerkit.EmptyStickerOutline
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.TestArtwork
import app.logdate.client.stickerkit.bake.StickerRenderer
import app.logdate.client.stickerkit.isCloseTo
import app.logdate.client.stickerkit.toAlphaMask
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pixel probes every platform's renderer must pass, called from desktopTest, iosTest and the
 * Robolectric androidHostTest. Positions come from StickerGeometry for 128 px artwork drawn at
 * 256 px: with the default 4% outline and shadow, the artwork maps to 12.5..237.3, the orange
 * square (artwork 32..96) to 68.7..181.1, the white border reaches about 9 px further (to
 * 190.1), and the shadow sits 6.2 px down and right (to 196.3).
 */
internal object StickerRenderingChecks {
    private const val CORNER_INSET = 2f
    private val flat = StickerStyle(tilt = 0f)

    fun dieCutLayers() {
        val artwork = TestArtwork.squareOnTransparent(128, 32 until 96)
        val outline = StickerContour.compute(artwork.toAlphaMask(), flat.outlineWidth)

        val pixels = StickerRenderer.render(artwork, outline, flat, 256).toPixelMap()

        assertTrue(pixels[124, 124].isCloseTo(TestArtwork.Orange), "artwork ${pixels[124, 124]}")
        assertTrue(pixels[62, 124].isCloseTo(Color.White), "border ${pixels[62, 124]}")
        assertShadow(pixels[193, 124])
        assertEquals(0f, pixels[4, 4].alpha)
    }

    fun shadowToggle() {
        val artwork = TestArtwork.squareOnTransparent(128, 32 until 96)
        val outline = StickerContour.compute(artwork.toAlphaMask(), flat.outlineWidth)

        val withShadow = StickerRenderer.render(artwork, outline, flat, 256).toPixelMap()
        val withoutShadow = StickerRenderer.render(artwork, outline, flat.copy(shadow = false), 256).toPixelMap()

        assertTrue(shadowPixelCount(withShadow) > 100)
        assertEquals(0, shadowPixelCount(withoutShadow))
    }

    fun circleHoldsWholeArtwork() {
        val artwork = TestArtwork.opaque(128, 128)
        val style = flat.copy(shape = StickerShape.CIRCLE)

        val pixels = StickerRenderer.render(artwork, EmptyStickerOutline, style, 256).toPixelMap()

        assertTrue(pixels[124, 124].isCloseTo(TestArtwork.Orange))
        assertArtworkCornersKept(pixels, 128, 128, style)
        assertTrue(pixels[5, 124].isCloseTo(Color.White), "ring ${pixels[5, 124]}")
        assertEquals(0f, pixels[14, 14].alpha, "box corner outside the circle")
    }

    fun everyShapeKeepsTheArtworkCorners() {
        for (shape in listOf(StickerShape.CIRCLE, StickerShape.ROUNDED_SQUARE, StickerShape.SCALLOP)) {
            for ((width, height) in listOf(128 to 96, 96 to 128, 128 to 128)) {
                val style = flat.copy(shape = shape)

                val pixels = StickerRenderer.render(TestArtwork.opaque(width, height), EmptyStickerOutline, style, 256).toPixelMap()

                assertArtworkCornersKept(pixels, width, height, style)
            }
        }
    }

    fun noShapeShadowsSilhouette() {
        val artwork = TestArtwork.squareOnTransparent(128, 32 until 96)

        val pixels = StickerRenderer.render(artwork, EmptyStickerOutline, flat.copy(shape = StickerShape.NONE), 256).toPixelMap()

        assertTrue(pixels[124, 124].isCloseTo(TestArtwork.Orange))
        assertShadow(pixels[190, 124])
        assertEquals(0f, pixels[58, 124].alpha)
    }

    fun tiltRotatesAroundCenter() {
        val bar = TestArtwork.opaque(128, 16)
        val style = StickerStyle(shape = StickerShape.NONE, shadow = false, tilt = 90f)

        val pixels = StickerRenderer.render(bar, EmptyStickerOutline, style, 256).toPixelMap()

        assertTrue(pixels[128, 128].isCloseTo(TestArtwork.Orange))
        assertTrue(pixels[128, 40].isCloseTo(TestArtwork.Orange), "the bar now runs vertically")
        assertEquals(0f, pixels[180, 128].alpha)
    }

    /** Opaque artwork must reach each of its corners: the pixel two pixels inside the corner is still the artwork. */
    private fun assertArtworkCornersKept(
        pixels: PixelMap,
        artworkWidth: Int,
        artworkHeight: Int,
        style: StickerStyle,
    ) {
        val rect =
            StickerGeometry
                .layout(
                    Size(pixels.width.toFloat(), pixels.height.toFloat()),
                    artworkWidth,
                    artworkHeight,
                    style,
                ).artworkRect
        val inside = rect.deflate(CORNER_INSET)
        for (corner in listOf(inside.topLeft, inside.topRight, inside.bottomRight, inside.bottomLeft)) {
            val x = if (corner.x < rect.center.x) ceil(corner.x).toInt() else floor(corner.x).toInt() - 1
            val y = if (corner.y < rect.center.y) ceil(corner.y).toInt() else floor(corner.y).toInt() - 1
            assertTrue(
                pixels[x, y].isCloseTo(TestArtwork.Orange),
                "${style.shape} $artworkWidth by $artworkHeight corner pixel $x, $y is ${pixels[x, y]}",
            )
        }
    }

    private fun assertShadow(color: Color) {
        assertTrue(color.alpha in 0.12f..0.25f && color.red < 0.1f, "shadow $color")
    }

    private fun shadowPixelCount(pixels: PixelMap): Int {
        var count = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.alpha in 0.1f..0.3f && color.red < 0.2f && color.green < 0.2f && color.blue < 0.2f) count++
            }
        }
        return count
    }
}
