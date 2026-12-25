package app.logdate.feature.postcards.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter

/** Draws a sheet of paper with a soft shadow under it. */
internal fun DrawScope.drawPaper(sheet: Size) {
    val spread = sheet.width * 0.012f
    for (step in SHADOW_STEPS downTo 1) {
        val grow = spread * step / 2
        drawRoundRect(
            color = CanvasPaint.shadow,
            topLeft = Offset(-grow, -grow + spread),
            size = Size(sheet.width + 2 * grow, sheet.height + 2 * grow),
            cornerRadius = CornerRadius(PAPER_CORNER + grow),
        )
    }
    drawRoundRect(CanvasPaint.paper, size = sheet, cornerRadius = CornerRadius(PAPER_CORNER))
}

/**
 * Draws [picture] into [bounds] in its own proportions, cropped to fill them or fitted inside.
 *
 * Until the picture is there and has faded in, [box] fills the bounds. A picture that can't be read has the
 * [unavailable] mark in its box.
 */
internal fun DrawScope.drawPicture(
    picture: Painter?,
    bounds: Rect,
    crop: Boolean,
    visibility: Float = 1f,
    box: Color? = CanvasPaint.missing.takeIf { crop },
    unavailable: Painter? = null,
) {
    if (box != null && (picture == null || visibility < 1f)) drawRect(box, bounds.topLeft, bounds.size)
    if (picture == null) {
        unavailable?.let { drawMark(it, bounds) }
        return
    }
    val source = picture.intrinsicSize.takeIf { it.isUsable } ?: bounds.size
    val horizontal = bounds.width / source.width
    val vertical = bounds.height / source.height
    val scale = if (crop) maxOf(horizontal, vertical) else minOf(horizontal, vertical)
    val drawn = Size(source.width * scale, source.height * scale)
    clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
        translate(bounds.center.x - drawn.width / 2, bounds.center.y - drawn.height / 2) {
            with(picture) { draw(drawn, alpha = visibility) }
        }
    }
}

/** Draws [mark] small in the middle of [bounds]. */
private fun DrawScope.drawMark(
    mark: Painter,
    bounds: Rect,
) {
    val side = minOf(bounds.minDimension * MARK_SHARE, MARK_SIZE)
    translate(bounds.center.x - side / 2, bounds.center.y - side / 2) {
        with(mark) { draw(Size(side, side), colorFilter = ColorFilter.tint(CanvasPaint.onMissing)) }
    }
}

private val Size.isUsable: Boolean
    get() = this != Size.Unspecified && width.isFinite() && height.isFinite() && width > 0 && height > 0

/**
 * Colors that are part of a finished piece rather than of the app around it. They never follow the theme: a
 * postcard made at night has to look the same in the morning and on someone else's phone.
 */
internal object CanvasPaint {
    val paper = Color.White
    val onPaper = Color(0xFF2E2B28)
    val shade = Color.Black.copy(alpha = 0.6f)
    val onShade = Color.White
    val shadow = Color.Black.copy(alpha = 0.05f)
    val missing = Color(0xFFD5D2CD)
    val onMissing = Color(0xFF5F5B55)

    /** Caption size on a photo that runs across slides follows one slide, not the whole width. */
    const val WIDEST_CAPTION = 0.8f
}

private const val PAPER_CORNER = 2f
private const val SHADOW_STEPS = 3
private const val MARK_SHARE = 0.3f
private const val MARK_SIZE = 40f
