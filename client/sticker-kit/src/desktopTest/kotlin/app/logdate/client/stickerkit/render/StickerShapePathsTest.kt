package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asSkiaPath
import app.logdate.client.stickerkit.EmptyStickerOutline
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.client.stickerkit.startGraphics
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StickerShapePathsTest {
    @BeforeTest
    fun setUp() = startGraphics()

    private val size = Size(100f, 100f)

    private companion object {
        /** Shapes touch the artwork's corners exactly, so points are tested this far inside them. */
        const val EDGE_TOLERANCE = 0.02f
    }

    @Test
    fun `a circle fills its square`() {
        val path = StickerShapePaths.circle(size)

        assertTrue(contains(path, 50f, 2f))
        assertFalse(contains(path, 3f, 3f))
    }

    @Test
    fun `rounded square corners use 22 percent of the side`() {
        val path = StickerShapePaths.roundedSquare(size)

        assertTrue(contains(path, 50f, 1f))
        assertTrue(contains(path, 8f, 8f))
        assertFalse(contains(path, 2f, 2f))
    }

    @Test
    fun `a scallop has 16 bumps that reach the edge`() {
        val path = StickerShapePaths.scallop(size)

        assertTrue(contains(path, 50f, 50f))
        assertTrue(contains(path, 99.5f, 50f))
        assertFalse(contains(path, 100.5f, 50f))
        val valley = PI / 16
        assertFalse(contains(path, (50 + 47.5 * cos(valley)).toFloat(), (50 + 47.5 * sin(valley)).toFloat()))
        var bumps = 0
        var wasInside = contains(path, 50f + 47.75f, 50f)
        for (step in 1..720) {
            val angle = 2 * PI * step / 720
            val inside = contains(path, (50 + 47.75 * cos(angle)).toFloat(), (50 + 47.75 * sin(angle)).toFloat())
            if (inside && !wasInside) bumps++
            wasInside = inside
        }
        assertEquals(16, bumps)
    }

    @Test
    fun `a die cut maps the outline into the artwork rectangle`() {
        val outline = StickerOutline(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

        val path = StickerShapePaths.dieCut(outline, Rect(10f, 20f, 30f, 60f))!!

        assertEquals(Rect(10f, 20f, 30f, 60f), path.getBounds())
        assertNull(StickerShapePaths.dieCut(EmptyStickerOutline, Rect(0f, 0f, 1f, 1f)))
    }

    @Test
    fun `the clip of every shaped sticker holds the whole artwork rectangle`() {
        for (shape in listOf(StickerShape.CIRCLE, StickerShape.ROUNDED_SQUARE, StickerShape.SCALLOP)) {
            for ((width, height) in listOf(100 to 100, 100 to 50, 50 to 100, 128 to 96, 96 to 128, 1024 to 768, 300 to 40, 40 to 300)) {
                val style = StickerStyle(shape = shape, tilt = 0f, shadow = false)
                val layout = StickerGeometry.layout(Size(400f, 400f), width, height, style)
                val clip = checkNotNull(StickerPaths.of(shape, layout, EmptyStickerOutline).artworkClip)

                for (point in perimeter(layout.artworkRect.deflate(EDGE_TOLERANCE))) {
                    assertTrue(contains(clip, point.x, point.y), "$shape clips the $width by $height artwork at $point")
                }
            }
        }
    }

    /** Points along the edges of [rect], including its corners. */
    private fun perimeter(rect: Rect): List<Offset> {
        val steps = 100
        return (0..steps).flatMap { step ->
            val fraction = step.toFloat() / steps
            val x = rect.left + fraction * rect.width
            val y = rect.top + fraction * rect.height
            listOf(Offset(x, rect.top), Offset(x, rect.bottom), Offset(rect.left, y), Offset(rect.right, y))
        }
    }

    private fun contains(
        path: Path,
        x: Float,
        y: Float,
    ): Boolean = path.asSkiaPath().contains(x, y)
}
