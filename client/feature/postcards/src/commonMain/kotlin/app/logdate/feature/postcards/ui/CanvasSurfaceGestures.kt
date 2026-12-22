package app.logdate.feature.postcards.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.exportArea
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/** Everything the gesture handler reads, replaced on each composition so a gesture always sees the latest. */
internal class SurfaceGestures(
    val document: PostcardDocument,
    val painter: CanvasPainter,
    val viewport: CanvasViewportState,
    val subject: ViewportSubject,
    val slidesInView: Int,
    val margin: Float,
    val editing: CanvasEditing?,
    val onSlideChange: (Int) -> Unit,
    val onTouch: (Boolean) -> Unit,
) {
    val selected: CanvasElement? get() = document.elements.find { it.id == editing?.selectedElementId }

    fun onEmptyTap(position: Offset) {
        if (editing?.selectedElementId != null) {
            editing.onSelect(null)
        } else {
            document.frame.slideAt(viewport.toCanvas(position).x)?.let(onSlideChange)
        }
    }

    /** What a drag from [position] does. */
    fun intentAt(
        position: Offset,
        reach: Float,
    ): DragIntent {
        val element = selected
        if (element != null) {
            val isOnCorner = painter.corners(element).any { (viewport.toScreen(it) - position).getDistance() <= reach }
            if (isOnCorner) return DragIntent.TurnAndResize(element.id)
            if (painter.isOn(element, viewport.toCanvas(position))) return DragIntent.Move(element.id)
        }
        if (editing?.isFrameResizable == true) {
            val frame = viewport.toScreen(document.frame.exportArea(subject.slide, painter.contentArea(document)))
            document.frame
                .draggableEdges()
                .minByOrNull { (it.middleOf(frame) - position).getDistance() }
                ?.takeIf { (it.middleOf(frame) - position).getDistance() <= reach * 2 }
                ?.let { return DragIntent.ResizeFrame(it) }
        }
        return DragIntent.Browse
    }

    /** Brings the slide a swipe was heading for into view. */
    fun settle(velocityX: Float) {
        if (viewport.isZoomed || subject.slideCount == 1) return
        val slideWidth = subject.slideWidth * viewport.scale
        val rest = fitPosition(subject, viewport.size, slidesInView, margin).offset.x
        val travelled = (rest - viewport.offset.x) / slideWidth
        val target =
            when {
                abs(velocityX) > SWIPE_VELOCITY -> {
                    if (velocityX <
                        0
                    ) {
                        ceil(travelled).coerceAtLeast(1f)
                    } else {
                        floor(travelled).coerceAtMost(-1f)
                    }
                }

                else -> {
                    travelled.roundToInt().toFloat()
                }
            }
        onSlideChange((subject.slide + target.toInt()).coerceIn(0, subject.slideCount - 1))
    }
}

internal sealed interface DragIntent {
    data class Move(
        val id: Uuid,
    ) : DragIntent

    data class TurnAndResize(
        val id: Uuid,
    ) : DragIntent

    data class ResizeFrame(
        val edge: FrameEdge,
    ) : DragIntent

    data object Browse : DragIntent
}

internal suspend fun PointerInputScope.detectSurfaceGestures(gestures: () -> SurfaceGestures) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val start = gestures()
        val fit = fitPosition(start.subject, start.viewport.size, start.slidesInView, start.margin).scale
        val drag = SurfaceDrag(start.intentAt(down.position, HandleReach.toPx()), zoomLimits = fit * MIN_ZOOM..fit * MAX_ZOOM)
        val velocity = VelocityTracker()
        var isBrowsing = false

        do {
            val event = awaitPointerEvent()
            val now = gestures()
            if (drag.hasStarted(event, now, viewConfiguration.touchSlop) && event.pointersDown > 0) {
                if (drag.apply(event, now)) {
                    isBrowsing = true
                    event.changes.firstOrNull()?.let { velocity.addPosition(it.uptimeMillis, it.position) }
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })

        if (isBrowsing) gestures().settle(velocity.calculateVelocity().x)
        gestures().onTouch(false)
    }
}

private val PointerEvent.pointersDown: Int get() = changes.count { it.pressed && it.previousPressed }

/** One drag or pinch, from the first finger down to the last one up. */
private class SurfaceDrag(
    private val intent: DragIntent,
    private val zoomLimits: ClosedFloatingPointRange<Float>,
) {
    var hasStarted = false
        private set
    private var pan = Offset.Zero
    private var zoom = 1f
    private var turn = 0f

    /** Whether the fingers have moved far enough to mean it. The first time, [now] is told that a change begins. */
    fun hasStarted(
        event: PointerEvent,
        now: SurfaceGestures,
        touchSlop: Float,
    ): Boolean {
        if (hasStarted) return true
        val isPinch = event.pointersDown >= 2
        pan += event.calculatePan()
        zoom *= event.calculateZoom()
        turn += event.calculateRotation()
        hasStarted = pan.getDistance() > touchSlop || (isPinch && (abs(1 - zoom) > ZOOM_SLOP || abs(turn) > TURN_SLOP))
        if (hasStarted) {
            now.onTouch(true)
            if (intent != DragIntent.Browse || (isPinch && now.selected != null)) now.editing?.actions?.begin()
        }
        return hasStarted
    }

    /** Does what [event] asks for. Returns true when it moved between slides. */
    fun apply(
        event: PointerEvent,
        now: SurfaceGestures,
    ): Boolean {
        val viewport = now.viewport
        val actions = now.editing?.actions
        val selected = now.selected
        val change = event.calculatePan()
        when {
            event.pointersDown >= 2 && actions != null && selected != null -> {
                actions.dragTransform(selected.id, event.calculateZoom(), event.calculateRotation())
                actions.dragMove(selected.id, change / viewport.scale)
            }

            event.pointersDown >= 2 -> {
                viewport.zoomBy(event.calculateZoom(), event.calculateCentroid(useCurrent = false), change, zoomLimits)
            }

            intent is DragIntent.Move -> {
                actions?.dragMove(intent.id, change / viewport.scale)
            }

            intent is DragIntent.TurnAndResize && selected != null -> {
                now.turnAndResize(selected, event.changes.first())
            }

            intent is DragIntent.ResizeFrame -> {
                now.resizeFrame(intent.edge, change)
            }

            viewport.isZoomed -> {
                viewport.offset += change
            }

            now.subject.slideCount > 1 -> {
                viewport.offset += Offset(change.x, 0f)
                return true
            }
        }
        return false
    }
}

/** Turns and resizes [element] so its corner follows [pointer]. */
private fun SurfaceGestures.turnAndResize(
    element: CanvasElement,
    pointer: PointerInputChange,
) {
    val size = painter.size(element)
    val center = viewport.toScreen(Offset(element.transform.x + size.width / 2, element.transform.y + size.height / 2))
    val before = pointer.previousPosition - center
    val after = pointer.position - center
    val scale = after.getDistance() / before.getDistance().coerceAtLeast(1f)
    editing?.actions?.dragTransform(element.id, scale, before.degreesTo(after))
}

/** Moves one [edge] of the frame and the one across from it, so the canvas stays centered. */
private fun SurfaceGestures.resizeFrame(
    edge: FrameEdge,
    change: Offset,
) {
    val grow = change / viewport.scale * 2f
    val width = subject.area.width / subject.slideCount
    val height = subject.area.height
    when (edge) {
        FrameEdge.LEFT -> editing?.onResizeFrame(width - grow.x, height)
        FrameEdge.RIGHT -> editing?.onResizeFrame(width + grow.x, height)
        FrameEdge.TOP -> editing?.onResizeFrame(width, height - grow.y)
        FrameEdge.BOTTOM -> editing?.onResizeFrame(width, height + grow.y)
    }
}

/** The angle in degrees from this direction to [other], taking the short way around. */
private fun Offset.degreesTo(other: Offset): Float {
    val degrees = (atan2(other.y, other.x) - atan2(y, x)) * 180f / PI.toFloat()
    return if (degrees > 180f) {
        degrees - 360f
    } else if (degrees < -180f) {
        degrees + 360f
    } else {
        degrees
    }
}

internal enum class FrameEdge(
    val isHorizontal: Boolean,
) {
    LEFT(false),
    TOP(true),
    RIGHT(false),
    BOTTOM(true),
    ;

    fun middleOf(frame: Rect): Offset =
        when (this) {
            LEFT -> frame.centerLeft
            TOP -> frame.topCenter
            RIGHT -> frame.centerRight
            BOTTOM -> frame.bottomCenter
        }
}

/** Slides keep their width, so only a postcard's sides can be dragged. */
internal fun CanvasFrame.draggableEdges(): List<FrameEdge> =
    if (format == CanvasFormat.CAROUSEL) listOf(FrameEdge.TOP, FrameEdge.BOTTOM) else FrameEdge.entries

internal fun CanvasViewportState.toScreen(area: CanvasArea): Rect =
    Rect(toScreen(Offset(area.left, area.top)), toScreen(Offset(area.right, area.bottom)))

private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 5f
private const val ZOOM_SLOP = 0.03f
private const val TURN_SLOP = 3f

/** Pixels a second at which a swipe turns to the next slide however short it was. */
private const val SWIPE_VELOCITY = 600f
private val HandleReach = 24.dp
