package app.logdate.feature.postcards.model

import kotlin.math.abs
import kotlin.math.round

/** Help with laying things out. Each one is a switch, and none of them changes what is saved or exported. */
enum class CanvasGuide {
    /** Items line up with the edges and middle of a slide, with each other, and with the lines that are shown. */
    SNAP,

    /** Lines that split each slide in thirds. */
    GRID,

    /** A line just inside each slide's edges. */
    MARGINS,
    ;

    companion object {
        /** Lining up is on because it shows nothing until something is dragged close to a line. */
        val default: Set<CanvasGuide> = setOf(SNAP)
    }
}

/** A line across the canvas at [position], drawn between [from] and [to] on the other axis. */
data class GuideLine(
    val isVertical: Boolean,
    val position: Float,
    val from: Float,
    val to: Float,
)

/** How far to move an item so it lines up, and the [lines] it then sits on. */
data class Snap(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val lines: List<GuideLine> = emptyList(),
)

/** The grid and margin lines [guides] show on [slides]. */
internal fun Set<CanvasGuide>.linesOn(slides: List<CanvasArea>): List<GuideLine> =
    slides.flatMap { slide ->
        val across = listOfNotNull(CanvasGuide.GRID.takeIf(::contains)?.let { slide.thirds() }, marginsOf(slide)).flatten()
        across.map { (isVertical, position) -> slide.line(isVertical, position) }
    }

private fun CanvasArea.thirds(): List<Pair<Boolean, Float>> =
    listOf(1, 2).flatMap { listOf(true to left + width * it / 3, false to top + height * it / 3) }

private fun Set<CanvasGuide>.marginsOf(slide: CanvasArea): List<Pair<Boolean, Float>>? =
    if (CanvasGuide.MARGINS in this) {
        listOf(
            true to slide.left + GUIDE_MARGIN,
            true to slide.right - GUIDE_MARGIN,
            false to slide.top + GUIDE_MARGIN,
            false to slide.bottom - GUIDE_MARGIN,
        )
    } else {
        null
    }

private fun CanvasArea.line(
    isVertical: Boolean,
    position: Float,
): GuideLine = if (isVertical) GuideLine(true, position, top, bottom) else GuideLine(false, position, left, right)

/**
 * What a dragged item can line up with.
 *
 * @param slides the slides, or empty for a free postcard, whose edges follow what is on it
 * @param others the areas of the other items
 * @param shown the grid and margin lines on screen
 */
class SnapTargets(
    private val slides: List<CanvasArea>,
    private val others: List<CanvasArea>,
    private val shown: List<GuideLine>,
) {
    /** The nearest place for [item] that lines it up, moving it no further than [reach] each way. */
    fun snap(
        item: CanvasArea,
        reach: Float,
    ): Snap {
        val near = slides.filter { it.overlaps(item.expandedBy(reach)) }
        val neighbors = if (slides.isEmpty()) others else others.filter { other -> near.any(other::overlaps) }
        val dx = offset(true, item, near, neighbors, reach)
        val dy = offset(false, item, near, neighbors, reach)
        val placed = CanvasArea(item.left + dx, item.top + dy, item.right + dx, item.bottom + dy)
        val lines = linesUnder(true, placed, near, neighbors) + linesUnder(false, placed, near, neighbors)
        return Snap(dx, dy, lines)
    }

    private fun offset(
        isVertical: Boolean,
        item: CanvasArea,
        near: List<CanvasArea>,
        neighbors: List<CanvasArea>,
        reach: Float,
    ): Float =
        places(isVertical, item, near, neighbors)
            .flatMap { place -> place.pulls(item.along(isVertical)) }
            .filter { abs(it) <= reach }
            .minByOrNull(::abs)
            ?: 0f

    private fun linesUnder(
        isVertical: Boolean,
        placed: CanvasArea,
        near: List<CanvasArea>,
        neighbors: List<CanvasArea>,
    ): List<GuideLine> =
        places(isVertical, placed, near, neighbors)
            .filter { place -> place.pulls(placed.along(isVertical)).any { abs(it) < ON_LINE } }
            .groupBy { round(it.line.position * 10) }
            .map { (_, same) -> same.first().line.copy(from = same.minOf { it.line.from }, to = same.maxOf { it.line.to }) }

    private fun places(
        isVertical: Boolean,
        item: CanvasArea,
        near: List<CanvasArea>,
        neighbors: List<CanvasArea>,
    ): List<Place> =
        near.flatMap { slide ->
            val (start, middle, end) = slide.along(isVertical)
            listOf(start, middle, end).map { Place(slide.line(isVertical, it), takesEdges = it != middle, takesMiddle = true) }
        } + shown.filter { it.isVertical == isVertical }.filter { line -> near.any { it.holds(line) } }.map { Place(it) } +
            neighbors.flatMap { other ->
                val (start, middle, end) = other.along(isVertical)
                val both = other.union(item)
                listOf(
                    Place(both.line(isVertical, start), takesMiddle = false),
                    Place(both.line(isVertical, middle), takesEdges = false),
                    Place(both.line(isVertical, end), takesMiddle = false),
                )
            }

    private fun CanvasArea.holds(line: GuideLine): Boolean =
        if (line.isVertical) line.position in left..right else line.from < right && line.to > left

    /** A line an item can rest on, with its edges, its middle or either. */
    private class Place(
        val line: GuideLine,
        val takesEdges: Boolean = true,
        val takesMiddle: Boolean = true,
    ) {
        fun pulls(item: Triple<Float, Float, Float>): List<Float> =
            listOfNotNull(
                (line.position - item.first).takeIf { takesEdges },
                (line.position - item.second).takeIf { takesMiddle },
                (line.position - item.third).takeIf { takesEdges },
            )
    }
}

/** Where this area starts, its middle, and where it ends, across or down. */
private fun CanvasArea.along(isVertical: Boolean): Triple<Float, Float, Float> =
    if (isVertical) Triple(left, (left + right) / 2, right) else Triple(top, (top + bottom) / 2, bottom)

/** [degrees], or the nearest quarter turn when it is within a few degrees of one. */
internal fun straightened(degrees: Float): Float {
    val quarter = round(degrees / QUARTER_TURN) * QUARTER_TURN
    return if (abs(degrees - quarter) <= STRAIGHTEN_REACH) quarter else degrees
}

/** How far inside a slide's edges its margin is, in canvas units. */
internal const val GUIDE_MARGIN = 24f

private const val ON_LINE = 0.1f
private const val QUARTER_TURN = 90f
private const val STRAIGHTEN_REACH = 3f
