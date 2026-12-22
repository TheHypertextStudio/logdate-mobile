package app.logdate.client.stickerkit

import app.logdate.client.stickerkit.contour.Chaikin
import app.logdate.client.stickerkit.contour.Components
import app.logdate.client.stickerkit.contour.EdgeSplit
import app.logdate.client.stickerkit.contour.Holes
import app.logdate.client.stickerkit.contour.MarchingSquares
import app.logdate.client.stickerkit.contour.Morphology
import app.logdate.client.stickerkit.contour.OutlineRadii
import app.logdate.client.stickerkit.contour.Simplify
import app.logdate.client.stickerkit.contour.WorkingGrid

/**
 * Computes a sticker's die-cut border in pure Kotlin, so every platform draws the same shape.
 *
 * 1. Alpha at or above 50% marks the silhouette on a working grid of at most 256 cells.
 * 2. Specks are dropped; an exact distance transform grows the silhouette by the outline
 *    width (a fraction of the long edge) and a closing pass fills narrow notches.
 * 3. Separate pieces are bridged into one, and enclosed holes are filled.
 * 4. Marching squares traces the edge and Ramer-Douglas-Peucker simplifies it. Edges beside
 *    convex corners that smoothing would cut deeper than half the outline width (and at least
 *    one cell) get a point one cell from the corner, and two Chaikin passes then round the
 *    corners and curves.
 *
 * Every decision about the shape is made in integer arithmetic. Two float operations remain,
 * and both are correctly rounded IEEE operations that give the same result on every platform:
 * [OutlineRadii] multiplies the width fraction by 1000 and rounds it once, and each output
 * coordinate is a single division of two exact integers. JVM and Kotlin/Native therefore return
 * identical points. Bump [ALGORITHM_VERSION] whenever the output for any mask changes.
 */
object StickerContour {
    const val ALGORITHM_VERSION: Int = 1

    private const val MIN_LOOP_VALUES = 6

    /** Smoothed coordinates are cell positions times this: doubled, then scaled by [EdgeSplit.SCALE] and [Chaikin.SCALE]. */
    private const val COORDINATE_SCALE = 2 * EdgeSplit.SCALE * Chaikin.SCALE

    fun compute(
        mask: AlphaMask,
        outlineWidthFraction: Float,
    ): StickerOutline {
        val traced = traceSilhouette(mask, outlineWidthFraction) ?: return EmptyStickerOutline
        val split = EdgeSplit.nearEnds(traced.loop, traced.radii.cutLimit)
        return normalize(Chaikin.smooth(split), traced.working, mask.width, mask.height)
    }

    /** The simplified outer edge of the grown silhouette, in doubled working-grid coordinates. */
    internal class TracedSilhouette(
        val loop: IntArray,
        val working: WorkingGrid,
        val radii: OutlineRadii,
    )

    internal fun traceSilhouette(
        mask: AlphaMask,
        outlineWidthFraction: Float,
    ): TracedSilhouette? {
        if (mask.width == 0 || mask.height == 0) return null
        val factor = WorkingGrid.factorFor(mask.width, mask.height)
        val longEdgeCells = WorkingGrid.cellsFor(maxOf(mask.width, mask.height), factor)
        val radii = OutlineRadii.of(outlineWidthFraction, longEdgeCells)
        val working = WorkingGrid.from(mask, factor, radii.padding)
        val grid = working.grid
        if (grid.isEmpty()) return null
        Components.removeSpecks(grid)
        Morphology.dilate(grid, radii.dilationMilli)
        Morphology.erode(grid, radii.closing)
        Components.bridge(grid, radii.bridge)
        Holes.fill(grid)
        val loop = Simplify.closedLoop(MarchingSquares.trace(grid))
        if (loop.size < MIN_LOOP_VALUES) return null
        return TracedSilhouette(loop, working, radii)
    }

    /**
     * A cell at padded position c covers artwork pixels from (c - padding) * factor, and its
     * sample sits at the cell's centre, so pixel x = (c - padding + 0.5) * factor. For artwork up
     * to the 1024 pixels the project allows, numerators and denominators are exact integers well
     * below 2^24, so the one division per coordinate rounds identically everywhere.
     */
    private fun normalize(
        scaled: IntArray,
        working: WorkingGrid,
        width: Int,
        height: Int,
    ): StickerOutline {
        val shift = COORDINATE_SCALE * working.padding - COORDINATE_SCALE / 2
        val xDenominator = (COORDINATE_SCALE.toLong() * width).toFloat()
        val yDenominator = (COORDINATE_SCALE.toLong() * height).toFloat()
        val points = FloatArray(scaled.size)
        for (i in scaled.indices step 2) {
            points[i] = ((scaled[i] - shift).toLong() * working.factor).toFloat() / xDenominator
            points[i + 1] = ((scaled[i + 1] - shift).toLong() * working.factor).toFloat() / yDenominator
        }
        return StickerOutline(points)
    }
}
