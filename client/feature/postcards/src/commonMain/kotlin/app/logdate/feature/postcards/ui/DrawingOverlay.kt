package app.logdate.feature.postcards.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.StrokeSize
import app.logdate.feature.postcards.model.drawnShape
import app.logdate.feature.postcards.model.inkStroke
import kotlin.uuid.Uuid

/** What dragging over the canvas does while drawing. */
sealed interface DrawingTool {
    data class Stroke(
        val tool: InkTool,
    ) : DrawingTool

    data class Shape(
        val kind: ShapeKind,
    ) : DrawingTool

    data object Eraser : DrawingTool
}

/**
 * What is being drawn on the canvas right now. It is drawn by whichever layer it will end up on, so nothing
 * jumps when it is let go.
 */
@Stable
internal class DrawingDraft {
    var element by mutableStateOf<CanvasElement?>(null)
        internal set
}

/** How dragging draws: the tool, its color and thickness, and what happens to the result. */
internal class DrawingSettings(
    val tool: DrawingTool,
    val color: String,
    val size: StrokeSize,
    val onDrawn: (CanvasElement) -> Unit,
    /** Removes what the eraser touches. */
    val onErase: (isTouched: (CanvasElement) -> Boolean) -> Unit,
    val onErased: () -> Unit,
)

/**
 * Draws or erases on the canvas under a finger, stylus or mouse, and hands over each finished stroke or shape.
 *
 * What is being drawn goes into [draft] in canvas units, so it doesn't change when it is let go. Once a stylus
 * has started a stroke, a resting palm can't add to it.
 */
@Composable
internal fun DrawingOverlay(
    settings: DrawingSettings,
    draft: DrawingDraft,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(settings)
    DisposableEffect(draft) { onDispose { draft.element = null } }
    Box(
        modifier.fillMaxSize().pointerInput(settings.tool, viewport) {
            if (settings.tool == DrawingTool.Eraser) {
                detectErasing(painter, viewport, reach = EraserReach.toPx()) { current }
            } else {
                detectDrawing(draft, viewport) { current }
            }
        },
    )
}

private suspend fun PointerInputScope.detectDrawing(
    draft: DrawingDraft,
    viewport: CanvasViewportState,
    settings: () -> DrawingSettings,
) {
    fun PointerInputChange.toPoints(): List<InkPoint> {
        // Fast strokes arrive several positions at a time.
        val positions = historical.map { it.position } + position
        return positions.map(viewport::toCanvas).map { InkPoint(it.x, it.y, strokePressure()) }
    }
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val id = Uuid.random()
        var points = down.toPoints()
        while (true) {
            val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
            if (!change.pressed) {
                settings().drawn(points, id)?.let(settings().onDrawn)
                break
            }
            points = points + change.toPoints()
            draft.element = settings().drawn(points, id)
            change.consume()
        }
        draft.element = null
    }
}

private suspend fun PointerInputScope.detectErasing(
    painter: CanvasPainter,
    viewport: CanvasViewportState,
    reach: Float,
    settings: () -> DrawingSettings,
) {
    fun eraseAt(position: Offset) =
        settings().onErase { painter.isTouchedByEraser(it, viewport.toCanvas(position), reach / viewport.scale) }
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        eraseAt(down.position)
        while (true) {
            val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
            if (!change.pressed) break
            change.historical.forEach { eraseAt(it.position) }
            eraseAt(change.position)
            change.consume()
        }
        settings().onErased()
    }
}

/** Draws [draft] over everything else on the canvas. */
@Composable
internal fun DraftOverlay(
    draft: DrawingDraft,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
) {
    Canvas(Modifier.fillMaxSize()) {
        val element = draft.element ?: return@Canvas
        withTransform({
            translate(viewport.offset.x, viewport.offset.y)
            scale(viewport.scale, viewport.scale, Offset.Zero)
        }) {
            with(painter) { drawPlaced(element, NoImages) }
        }
    }
}

private fun DrawingSettings.drawn(
    points: List<InkPoint>,
    id: Uuid,
): CanvasElement? =
    when (tool) {
        is DrawingTool.Stroke -> {
            inkStroke(points, tool.tool, color, size, id = id)
        }

        is DrawingTool.Shape -> {
            drawnShape(
                tool.kind,
                points.first().x,
                points.first().y,
                points.last().x,
                points.last().y,
                color,
                size,
                id = id,
            )
        }

        DrawingTool.Eraser -> {
            null
        }
    }

/** How wide the eraser is, from its middle to its edge. */
private val EraserReach = 12.dp

/** Fingers and mice report pressure that says nothing about how hard someone presses. */
private fun PointerInputChange.strokePressure(): Float = if (type == PointerType.Stylus) pressure.coerceIn(0.2f, 1.5f) else 1f

private object NoImages : CanvasImages {
    override fun photo(uri: String) = null

    override fun sticker(ref: Uuid) = null
}
