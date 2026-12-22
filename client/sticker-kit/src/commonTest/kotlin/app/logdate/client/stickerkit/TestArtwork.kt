package app.logdate.client.stickerkit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

/**
 * Makes bitmaps and canvases usable in a test that shows no UI. Compose for desktop and iOS sets up its
 * graphics when the first scene opens, which the app always does before it draws a sticker.
 */
internal expect fun startGraphics()

/** Artwork drawn in code for rendering tests on every platform. */
internal object TestArtwork {
    val Orange = Color(0xFFF2A65A)

    fun draw(
        width: Int,
        height: Int,
        block: DrawScope.() -> Unit,
    ): ImageBitmap {
        startGraphics()
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat()), block)
        return image
    }

    fun opaque(
        width: Int,
        height: Int,
    ): ImageBitmap = draw(width, height) { drawRect(Orange) }

    /** An orange square covering [square] on both axes of a transparent [size] by [size] image. */
    fun squareOnTransparent(
        size: Int,
        square: IntRange,
    ): ImageBitmap =
        draw(size, size) {
            val side = square.count().toFloat()
            drawRect(Orange, topLeft = Offset(square.first.toFloat(), square.first.toFloat()), size = Size(side, side))
        }
}

internal fun Color.isCloseTo(
    other: Color,
    tolerance: Float = 0.04f,
): Boolean =
    abs(red - other.red) <= tolerance &&
        abs(green - other.green) <= tolerance &&
        abs(blue - other.blue) <= tolerance &&
        abs(alpha - other.alpha) <= tolerance
