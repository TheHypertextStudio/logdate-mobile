package app.logdate.client.stickerkit.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.shared.model.stickers.StickerShape
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Backing shapes as Compose paths with their top-left at the origin of the given size. */
internal object StickerShapePaths {
    const val ROUNDED_CORNER_FRACTION: Float = 0.22f
    const val SCALLOP_BUMPS: Int = 16

    /** Each bump's radius as a fraction of the shape's radius. */
    const val SCALLOP_BUMP_FRACTION: Float = 0.2f
    private const val MIN_OUTLINE_VALUES = 6
    private const val DEGREES_PER_RADIAN = (180.0 / PI).toFloat()

    fun circle(size: Size): Path = Path().apply { addOval(Rect(Offset.Zero, size)) }

    /** A rounded rectangle whose corner radius is 22% of its shorter side. */
    fun roundedSquare(size: Size): Path =
        Path().apply {
            addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(ROUNDED_CORNER_FRACTION * size.minDimension)))
        }

    /**
     * A ring of [bumps] overlapping circles whose outer edge is traced as one path. Bump
     * centres sit at 80% of the radius and each bump's radius is 20%, so the peaks reach the
     * edge and the valleys dip to about 91%.
     */
    fun scallop(
        size: Size,
        bumps: Int = SCALLOP_BUMPS,
    ): Path {
        val profile = ScallopProfile(size.minDimension / 2f, bumps)
        val center = Offset(size.width / 2f, size.height / 2f)
        val path = Path()
        for (i in 0 until bumps) {
            val angle = 2f * PI.toFloat() * i / bumps
            val bumpCenter = Offset(center.x + profile.ring * cos(angle), center.y + profile.ring * sin(angle))
            path.arcTo(
                rect = Rect(bumpCenter, profile.bumpRadius),
                startAngleDegrees = (angle - profile.spread) * DEGREES_PER_RADIAN,
                sweepAngleDegrees = 2f * profile.spread * DEGREES_PER_RADIAN,
                forceMoveTo = i == 0,
            )
        }
        path.close()
        return path
    }

    /** How far a scallop's valleys reach from its center, as a fraction of its outer radius. */
    fun scallopValleyFraction(bumps: Int = SCALLOP_BUMPS): Float = ScallopProfile(1f, bumps).valley

    /** The side of the square that holds the smallest [circle] containing a [width] by [height] rectangle. */
    fun circleSideHolding(
        width: Float,
        height: Float,
    ): Float = hypot(width, height)

    /**
     * The side of the square that holds the smallest [scallop] whose valleys touch the circle
     * through the rectangle's corners, so the bumps only add to what contains the rectangle.
     */
    fun scallopSideHolding(
        width: Float,
        height: Float,
        bumps: Int = SCALLOP_BUMPS,
    ): Float = hypot(width, height) / scallopValleyFraction(bumps)

    /**
     * The side of the smallest [roundedSquare] that contains a [width] by [height] rectangle
     * centered in it. Take the rectangle's half extents a >= b, the square's half side t and its
     * corner arc, which has radius 2ct and its center kt from the middle, where c is
     * [ROUNDED_CORNER_FRACTION] and k = 1 - 2c. While b <= ka the rectangle's corners sit on the
     * straight edges at t = a. Otherwise they sit on the arc, where
     * (a - kt)^2 + (b - kt)^2 = (2ct)^2; its smaller root in t is the answer. The shapes nest as
     * t grows, so no smaller square contains the corners.
     */
    fun roundedSquareSideHolding(
        width: Float,
        height: Float,
    ): Float {
        val a = max(width, height) / 2.0
        val b = min(width, height) / 2.0
        val k = 1.0 - 2.0 * ROUNDED_CORNER_FRACTION
        if (b <= k * a) return (2.0 * a).toFloat()
        val m = 2.0 * ROUNDED_CORNER_FRACTION
        val lead = 2.0 * k * k - m * m
        val sum = a + b
        val t = (k * sum - sqrt(k * k * sum * sum - lead * (a * a + b * b))) / lead
        return (2.0 * t).toFloat()
    }

    /** The outline mapped into [artworkRect], or null when there is no outline. */
    fun dieCut(
        outline: StickerOutline,
        artworkRect: Rect,
    ): Path? {
        val points = outline.points
        if (points.size < MIN_OUTLINE_VALUES) return null
        val path = Path()
        path.moveTo(artworkRect.left + points[0] * artworkRect.width, artworkRect.top + points[1] * artworkRect.height)
        for (i in 2 until points.size step 2) {
            path.lineTo(artworkRect.left + points[i] * artworkRect.width, artworkRect.top + points[i + 1] * artworkRect.height)
        }
        path.close()
        return path
    }
}

/**
 * The measurements of one scallop of outer radius [outer]: [bumps] circles of [bumpRadius]
 * centered [ring] from the middle. Neighbouring bumps cross at [valley] from the middle, and
 * each bump's arc between its crossings spans [spread] either side of its own direction.
 */
private class ScallopProfile(
    outer: Float,
    bumps: Int,
) {
    val bumpRadius = outer * StickerShapePaths.SCALLOP_BUMP_FRACTION
    val ring = outer - bumpRadius
    val valley: Float
    val spread: Float

    init {
        val half = (PI / bumps).toFloat()
        val reach = sqrt(bumpRadius * bumpRadius - (ring * sin(half)) * (ring * sin(half)))
        valley = ring * cos(half) + reach
        spread = atan2(valley * sin(half), valley * cos(half) - ring)
    }
}

/**
 * The paths one sticker is drawn with, in drawing coordinates before tilt: the [backing] in the
 * outline color (null for no shape, or a die cut with no outline) and the [artworkClip] that
 * circle, rounded square and scallop draw their artwork through. Those shapes are sized to
 * contain the whole artwork, so the clip only matters if a path ever stopped containing it.
 */
internal class StickerPaths(
    val backing: Path?,
    val artworkClip: Path?,
) {
    companion object {
        fun of(
            shape: StickerShape,
            layout: StickerLayout,
            outline: StickerOutline,
        ): StickerPaths {
            val box = layout.boxRect
            val inner = box.deflate(layout.margin)
            return when (shape) {
                StickerShape.DIE_CUT -> StickerPaths(StickerShapePaths.dieCut(outline, layout.artworkRect), null)
                StickerShape.CIRCLE -> shaped(box, inner) { StickerShapePaths.circle(it) }
                StickerShape.ROUNDED_SQUARE -> shaped(box, inner) { StickerShapePaths.roundedSquare(it) }
                StickerShape.SCALLOP -> shaped(box, inner) { StickerShapePaths.scallop(it) }
                StickerShape.NONE -> StickerPaths(null, null)
            }
        }

        private fun shaped(
            outer: Rect,
            inner: Rect,
            build: (Size) -> Path,
        ): StickerPaths =
            StickerPaths(
                backing = build(outer.size).apply { translate(outer.topLeft) },
                artworkClip = build(inner.size).apply { translate(inner.topLeft) },
            )
    }
}
