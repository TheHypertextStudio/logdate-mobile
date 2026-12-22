package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.client.stickerkit.contour.OutlineRadii
import app.logdate.client.stickerkit.contour.WorkingGrid
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where a sticker's layers sit inside a drawing area before tilt: the backing's box, the
 * artwork inside it, the room reserved around the artwork ([margin]) and the shadow's offset.
 * [margin] is the outline width in pixels; for die cut it also includes the grid allowance.
 * Only shaped stickers read it, to inset the clip their artwork is drawn through.
 */
internal class StickerLayout(
    val boxRect: Rect,
    val artworkRect: Rect,
    val margin: Float,
    val shadowOffset: Offset,
    val tilt: Float,
) {
    val boxCenter: Offset get() = boxRect.center
}

/**
 * Sizes a sticker the way an image is sized: scaled uniformly and centered, with room inside
 * the area for the outline, the tilt and the paper shadow. The box is the artwork plus the
 * outline on every side for die-cut stickers and the artwork alone for no shape. Circle,
 * rounded square and scallop stickers are squares whose inner shape, the box less the outline
 * on every side, grows until it contains the artwork's whole rectangle, so no shape cuts a
 * corner off the artwork.
 *
 * A die-cut outline follows the artwork's silhouette on a coarse working grid, so its points
 * can pass the outline width by two working cells; the die-cut margin reserves them. Outlines
 * are computed at the width rounded to a hundredth of the long edge (`OutlineCache`), so the
 * die-cut margin reserves the larger of the style's width and that rounded width.
 */
internal object StickerGeometry {
    /** The shadow sits this fraction of the box's long edge down and right of the backing. */
    const val SHADOW_OFFSET_FRACTION: Float = 0.025f

    /** Outline widths are clamped to a quarter of the artwork's long edge. */
    const val MAX_OUTLINE_FRACTION: Float = OutlineRadii.MAX_FRACTION

    /** Working cells a die-cut outline can reach past its width: grid rounding, then many-piece bridging. */
    private const val DIE_CUT_EXTRA_CELLS = 2
    private const val DEGREES_PER_HALF_TURN = 180f

    fun intrinsicSize(
        artworkWidth: Int,
        artworkHeight: Int,
        style: StickerStyle,
    ): Size = extent(boxSize(artworkWidth.toFloat(), artworkHeight.toFloat(), style), style)

    fun layout(
        area: Size,
        artworkWidth: Int,
        artworkHeight: Int,
        style: StickerStyle,
    ): StickerLayout {
        val width = artworkWidth.toFloat()
        val height = artworkHeight.toFloat()
        val box = boxSize(width, height, style)
        val extent = extent(box, style)
        val scale = if (extent.width > 0f && extent.height > 0f) min(area.width / extent.width, area.height / extent.height) else 0f
        val rotated = rotatedSize(box, tiltOf(style))
        val scaledBox = Size(box.width * scale, box.height * scale)
        val boxTopLeft =
            Offset(
                (area.width - extent.width * scale) / 2f + (rotated.width * scale - scaledBox.width) / 2f,
                (area.height - extent.height * scale) / 2f + (rotated.height * scale - scaledBox.height) / 2f,
            )
        val shadow = shadowDistance(box, style) * scale
        return StickerLayout(
            boxRect = Rect(boxTopLeft, scaledBox),
            artworkRect = Rect(boxTopLeft + artworkInset(width, height, style) * scale, Size(width * scale, height * scale)),
            margin = outlineMargin(width, height, style) * scale,
            shadowOffset = Offset(shadow, shadow),
            tilt = tiltOf(style),
        )
    }

    /**
     * The room to reserve around the artwork, in the artwork's pixels: the outline width and, for
     * die cut, the larger of the style's width and the cache-rounded width, plus two working cells
     * of the outline's grid. [width] and [height] are the artwork's whole pixel size.
     */
    fun outlineMargin(
        width: Float,
        height: Float,
        style: StickerStyle,
    ): Float {
        if (style.shape == StickerShape.NONE) return 0f
        return reservedFraction(style) * max(width, height) + gridAllowance(width, height, style.shape)
    }

    /** The outline width drawing uses, as a fraction of the long edge: 0 when not a number, otherwise clamped to 0..[MAX_OUTLINE_FRACTION]. */
    fun outlineFractionOf(style: StickerStyle): Float =
        if (style.outlineWidth.isNaN()) 0f else style.outlineWidth.coerceIn(0f, MAX_OUTLINE_FRACTION)

    /** The tilt drawing uses, in degrees: infinite or not a number is 0. */
    fun tiltOf(style: StickerStyle): Float = if (style.tilt.isFinite()) style.tilt else 0f

    private fun reservedFraction(style: StickerStyle): Float {
        val fraction = outlineFractionOf(style)
        if (style.shape != StickerShape.DIE_CUT) return fraction
        return max(fraction, OutlineCache.bucketWidth(OutlineCache.widthBucket(style.outlineWidth)))
    }

    fun boxSize(
        width: Float,
        height: Float,
        style: StickerStyle,
    ): Size {
        val margin = outlineMargin(width, height, style)
        return when (style.shape) {
            StickerShape.DIE_CUT -> Size(width + 2 * margin, height + 2 * margin)
            StickerShape.CIRCLE -> square(StickerShapePaths.circleSideHolding(width, height) + 2 * margin)
            StickerShape.ROUNDED_SQUARE -> square(StickerShapePaths.roundedSquareSideHolding(width, height) + 2 * margin)
            StickerShape.SCALLOP -> square(StickerShapePaths.scallopSideHolding(width, height) + 2 * margin)
            StickerShape.NONE -> Size(width, height)
        }
    }

    private fun square(side: Float): Size = Size(side, side)

    /** The artwork's top-left inside the box: centered for every shape. */
    fun artworkInset(
        width: Float,
        height: Float,
        style: StickerStyle,
    ): Offset {
        val box = boxSize(width, height, style)
        return Offset((box.width - width) / 2f, (box.height - height) / 2f)
    }

    private fun gridAllowance(
        width: Float,
        height: Float,
        shape: StickerShape,
    ): Float {
        if (shape != StickerShape.DIE_CUT || width <= 0f || height <= 0f) return 0f
        return (DIE_CUT_EXTRA_CELLS * WorkingGrid.factorFor(width.toInt(), height.toInt())).toFloat()
    }

    private fun shadowDistance(
        box: Size,
        style: StickerStyle,
    ): Float = if (style.shadow) SHADOW_OFFSET_FRACTION * max(box.width, box.height) else 0f

    private fun rotatedSize(
        box: Size,
        degrees: Float,
    ): Size {
        val radians = degrees * PI.toFloat() / DEGREES_PER_HALF_TURN
        val c = abs(cos(radians))
        val s = abs(sin(radians))
        return Size(box.width * c + box.height * s, box.width * s + box.height * c)
    }

    private fun extent(
        box: Size,
        style: StickerStyle,
    ): Size {
        val rotated = rotatedSize(box, tiltOf(style))
        val shadow = shadowDistance(box, style)
        return Size(rotated.width + shadow, rotated.height + shadow)
    }
}
