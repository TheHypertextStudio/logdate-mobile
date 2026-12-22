package app.logdate.client.stickerkit.contour

import kotlin.math.roundToInt

/**
 * The outline width converted to working-grid cells. The width fraction is multiplied by 1000
 * and rounded once, in [of]; everything after that is integer arithmetic. [radiusMilli] is the
 * outline width in thousandths of a cell; [closing] (the notch-filling radius) and [bridge]
 * (half the width of a bridge between pieces) are whole cells.
 */
internal class OutlineRadii(
    val radiusMilli: Long,
    val closing: Int,
    val bridge: Int,
) {
    /** Dilation radius: the outline width plus the closing radius that erosion removes again. */
    val dilationMilli: Long get() = radiusMilli + closing * MILLI_PER_CELL

    /**
     * How deep, in whole cells, smoothing may cut a convex corner before [EdgeSplit] bounds it:
     * half the outline width, and at least one cell. The outline already reaches the full width
     * past the artwork, so a cut this deep still leaves the artwork covered.
     */
    val cutLimit: Int get() = maxOf(1L, radiusMilli / HALF_WIDTH_DIVISOR).toInt()

    /** Empty cells around the artwork, so dilation never reaches the grid's border. */
    val padding: Int get() = ((dilationMilli + MILLI_PER_CELL - 1) / MILLI_PER_CELL).toInt() + EDGE_CELLS

    companion object {
        const val MAX_FRACTION: Float = 0.25f
        private const val MILLI_PER_CELL: Long = 1_000L
        private const val EDGE_CELLS = 2
        private const val HALF_WIDTH_DIVISOR: Long = 2 * MILLI_PER_CELL

        fun of(
            outlineWidthFraction: Float,
            longEdgeCells: Int,
        ): OutlineRadii {
            val fraction = if (outlineWidthFraction.isNaN()) 0f else outlineWidthFraction.coerceIn(0f, MAX_FRACTION)
            val radiusMilli = (fraction * MILLI_PER_CELL).roundToInt().toLong() * longEdgeCells
            val wholeCells = (radiusMilli / MILLI_PER_CELL).toInt()
            return OutlineRadii(
                radiusMilli = radiusMilli,
                closing = maxOf(1, wholeCells / 3),
                bridge = maxOf(1, wholeCells / 2),
            )
        }
    }
}
