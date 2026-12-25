package app.logdate.feature.postcards.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.uuid.Uuid

/** How thick a line is drawn. */
enum class StrokeSize(
    val scale: Float,
) {
    THIN(1f),
    MEDIUM(2.5f),
    THICK(6f),
}

/** The stroke through [points], given in canvas units, or null when there is nothing to draw yet. */
fun inkStroke(
    points: List<InkPoint>,
    tool: InkTool,
    color: String,
    size: StrokeSize = StrokeSize.THIN,
    zIndex: Int = 0,
    id: Uuid = Uuid.random(),
): CanvasElement.Ink? {
    if (points.size < 2) return null
    val left = points.minOf { it.x }
    val top = points.minOf { it.y }
    return CanvasElement.Ink(
        id = id,
        tool = tool,
        color = color,
        strokeWidth = (if (tool == InkTool.HIGHLIGHTER) HIGHLIGHTER_WIDTH else PEN_WIDTH) * size.scale,
        points = points.map { it.copy(x = it.x - left, y = it.y - top) },
        transform = ElementTransform(x = left, y = top),
        zIndex = zIndex,
    )
}

/**
 * The shape dragged from ([startX], [startY]) to ([endX], [endY]), or null when the drag was too short to mean
 * one. A line or arrow is level in its own box and turned to follow the drag, so it can point any way.
 */
fun drawnShape(
    kind: ShapeKind,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    color: String,
    size: StrokeSize = StrokeSize.THIN,
    zIndex: Int = 0,
    id: Uuid = Uuid.random(),
): CanvasElement.Shape? {
    val length = hypot(endX - startX, endY - startY)
    if (length < MIN_SHAPE_LENGTH) return null
    val isLine = kind == ShapeKind.LINE || kind == ShapeKind.ARROW
    val width = if (isLine) length else abs(endX - startX)
    val height = if (isLine) LINE_BOX_HEIGHT else abs(endY - startY)
    return CanvasElement.Shape(
        id = id,
        shapeKind = kind,
        color = color,
        strokeWidth = PEN_WIDTH * size.scale,
        width = width,
        height = height,
        transform =
            ElementTransform(
                x = (startX + endX - width) / 2,
                y = (startY + endY - height) / 2,
                rotation = if (isLine) atan2(endY - startY, endX - startX) * 180f / PI.toFloat() else 0f,
            ),
        zIndex = zIndex,
    )
}

private const val PEN_WIDTH = 4f
private const val HIGHLIGHTER_WIDTH = 18f
private const val MIN_SHAPE_LENGTH = 8f

/** Tall enough to tap a thin line. */
private const val LINE_BOX_HEIGHT = 24f
