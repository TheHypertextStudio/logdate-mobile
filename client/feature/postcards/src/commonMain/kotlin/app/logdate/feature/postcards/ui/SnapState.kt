package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.GuideLine
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.SnapTargets
import app.logdate.feature.postcards.model.linesOn
import app.logdate.feature.postcards.model.straightened

/** The lines the item being dragged sits on. They stay in [lines] while they fade after [clear]. */
@Stable
internal class SnapLines {
    var lines by mutableStateOf(emptyList<GuideLine>())
        private set
    var isShown by mutableStateOf(false)
        private set

    fun show(found: List<GuideLine>) {
        if (found.isNotEmpty()) lines = found
        isShown = found.isNotEmpty()
    }

    fun clear() {
        isShown = false
    }
}

/**
 * Where a dragged item would be without snapping, next to where it was put.
 *
 * Keeping both means an item leaves a line as soon as the finger is far enough from it, and small movements
 * are never lost.
 *
 * @param onLineUp called each time the item reaches a line, or a straight angle, it was not on before
 */
internal class SnappingDrag(
    start: ElementTransform,
    private val onLineUp: () -> Unit,
) {
    private var free = Offset(start.x, start.y)
    private var placed = free
    private var freeTurn = start.rotation
    private var placedTurn = start.rotation

    /** The lines the item sits on, or null until the first movement, so resting on a line is not an arrival. */
    private var resting: Set<Pair<Boolean, Float>>? = null

    /** Moves by [change] and returns how far the item goes. [item] is its area on the canvas when placed at the origin. */
    fun move(
        change: Offset,
        item: CanvasArea,
        targets: SnapTargets?,
        reach: Float,
        lines: SnapLines,
    ): Offset {
        val before = resting ?: targets?.snap(item.movedBy(placed), 0f)?.lines.keys()
        free += change
        val snap = targets?.snap(item.movedBy(free), reach)
        val now = snap?.lines.keys()
        if ((now - before).isNotEmpty()) onLineUp()
        resting = now
        lines.show(snap?.lines.orEmpty())
        val next = free + Offset(snap?.dx ?: 0f, snap?.dy ?: 0f)
        return (next - placed).also { placed = next }
    }

    /** Moves by [change] without snapping, as two fingers do. */
    fun moveFreely(change: Offset): Offset {
        placed += change
        free = placed
        resting = null
        return change
    }

    /** Turns by [degrees] and returns how far the item turns. */
    fun turn(
        degrees: Float,
        isSnapping: Boolean,
    ): Float {
        freeTurn += degrees
        val next = if (isSnapping) straightened(freeTurn) else freeTurn
        if (next != freeTurn && next != placedTurn) onLineUp()
        return (next - placedTurn).also { placedTurn = next }
    }

    private fun List<GuideLine>?.keys(): Set<Pair<Boolean, Float>> = orEmpty().mapTo(mutableSetOf()) { it.isVertical to it.position }
}

private fun CanvasArea.movedBy(by: Offset) = CanvasArea(left + by.x, top + by.y, right + by.x, bottom + by.y)

/** What [moving] can line up with, or null when lining up is off. Drawings are left out: their edges mean little. */
internal fun PostcardDocument.snapTargets(
    moving: CanvasElement,
    guides: Set<CanvasGuide>,
    painter: CanvasPainter,
): SnapTargets? {
    if (CanvasGuide.SNAP !in guides) return null
    val slides = guidedSlides()
    val others = elements.filter { it.id != moving.id && it !is CanvasElement.Ink }.map(painter::area)
    return SnapTargets(slides, others, guides.linesOn(slides))
}

/** The slides guides are drawn on. A free postcard has none, because its edges move with what is on it. */
internal fun PostcardDocument.guidedSlides(): List<CanvasArea> = if (frame.isFree) emptyList() else slideAreas(null)
