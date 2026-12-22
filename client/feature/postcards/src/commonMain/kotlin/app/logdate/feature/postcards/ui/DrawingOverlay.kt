package app.logdate.feature.postcards.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.InkPoint
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.drawnShape
import app.logdate.feature.postcards.model.inkStroke
import kotlin.uuid.Uuid

/** What dragging over the canvas draws. */
sealed interface DrawingTool {
    data class Stroke(
        val tool: InkTool,
    ) : DrawingTool

    data class Shape(
        val kind: ShapeKind,
    ) : DrawingTool
}

/**
 * Draws on the canvas under a finger, stylus or mouse, and hands over each finished stroke or shape.
 *
 * What is being drawn goes through [painter] in canvas units, so it doesn't change when it is let go. Once a
 * stylus has started a stroke, a resting palm can't add to it.
 */
@Composable
internal fun DrawingOverlay(
    tool: DrawingTool,
    color: String,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
    onDrawn: (CanvasElement) -> Unit,
    modifier: Modifier = Modifier,
) {
    var points by remember { mutableStateOf(emptyList<InkPoint>()) }
    val draftId = remember { Uuid.random() }
    val currentOnDrawn by rememberUpdatedState(onDrawn)
    val draft = drawn(tool, points, color, draftId)

    Canvas(
        modifier.fillMaxSize().pointerInput(tool, color, viewport) {
            fun PointerInputChange.toPoint(): InkPoint = viewport.toCanvas(position).let { InkPoint(it.x, it.y, strokePressure()) }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                points = listOf(down.toPoint())
                while (true) {
                    val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                    if (!change.pressed) {
                        drawn(tool, points, color, Uuid.random())?.let(currentOnDrawn)
                        break
                    }
                    // Fast strokes arrive several positions at a time.
                    points =
                        points +
                        change.historical.map {
                            viewport.toCanvas(it.position).let { at ->
                                InkPoint(at.x, at.y, change.strokePressure())
                            }
                        } +
                        change.toPoint()
                    change.consume()
                }
                points = emptyList()
            }
        },
    ) {
        if (draft == null) return@Canvas
        val size = painter.size(draft)
        withTransform({
            translate(viewport.offset.x, viewport.offset.y)
            scale(viewport.scale, viewport.scale, Offset.Zero)
            translate(draft.transform.x, draft.transform.y)
            rotate(draft.transform.rotation, Offset(size.width / 2, size.height / 2))
        }) {
            with(painter) { drawElement(draft, NoImages) }
        }
    }
}

private fun drawn(
    tool: DrawingTool,
    points: List<InkPoint>,
    color: String,
    id: Uuid,
): CanvasElement? =
    when (tool) {
        is DrawingTool.Stroke -> {
            inkStroke(points, tool.tool, color, id = id)
        }

        is DrawingTool.Shape -> {
            points
                .takeIf {
                    it.size > 1
                }?.let { drawnShape(tool.kind, it.first().x, it.first().y, it.last().x, it.last().y, color, id = id) }
        }
    }

/** Fingers and mice report pressure that says nothing about how hard someone presses. */
private fun PointerInputChange.strokePressure(): Float = if (type == PointerType.Stylus) pressure.coerceIn(0.2f, 1.5f) else 1f

private object NoImages : CanvasImages {
    override fun photo(uri: String) = null

    override fun sticker(ref: Uuid) = null
}
