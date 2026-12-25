package app.logdate.feature.postcards.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.ShapeKind
import kotlin.math.cos
import kotlin.math.sin

internal fun DrawScope.drawInk(element: CanvasElement.Ink) {
    val alpha = if (element.tool == InkTool.HIGHLIGHTER) HIGHLIGHTER_ALPHA else 1f
    val color = parseColor(element.color)
    if (element.tool == InkTool.HIGHLIGHTER) {
        // One path, so a see-through stroke does not darken where its segments meet.
        val path = Path()
        element.points.forEachIndexed { index, point ->
            if (index == 0) {
                path.moveTo(point.x, point.y)
            } else {
                path.lineTo(point.x, point.y)
            }
        }
        drawPath(path, color, alpha, Stroke(element.strokeWidth, cap = StrokeCap.Round))
        return
    }
    element.points.zipWithNext { from, to ->
        drawLine(
            color = color,
            start = Offset(from.x, from.y),
            end = Offset(to.x, to.y),
            strokeWidth = (element.strokeWidth * (from.pressure + to.pressure) / 2).coerceAtLeast(MIN_STROKE_WIDTH),
            cap = StrokeCap.Round,
            alpha = alpha,
        )
    }
}

internal fun DrawScope.drawShape(element: CanvasElement.Shape) {
    val bounds = Size(element.width, element.height)
    val color = parseColor(element.color)
    val outline = Stroke(element.strokeWidth, cap = StrokeCap.Round)
    val fill = element.fillColor?.let(::parseColor)
    val middle = element.height / 2
    val end = Offset(element.width, middle)
    when (element.shapeKind) {
        ShapeKind.RECTANGLE -> {
            val corner = CornerRadius(SHAPE_CORNER)
            fill?.let { drawRoundRect(it, size = bounds, cornerRadius = corner, style = Fill) }
            drawRoundRect(color, size = bounds, cornerRadius = corner, style = outline)
        }

        ShapeKind.CIRCLE -> {
            fill?.let { drawOval(it, size = bounds, style = Fill) }
            drawOval(color, size = bounds, style = outline)
        }

        ShapeKind.LINE -> {
            drawLine(color, Offset(0f, middle), end, element.strokeWidth, StrokeCap.Round)
        }

        ShapeKind.ARROW -> {
            drawLine(color, Offset(0f, middle), end, element.strokeWidth, StrokeCap.Round)
            val head = element.strokeWidth * ARROW_HEAD_SCALE
            for (side in listOf(-ARROW_HEAD_ANGLE, ARROW_HEAD_ANGLE)) {
                val barb = Offset(end.x - head * cos(side), end.y - head * sin(side))
                drawLine(color, end, barb, element.strokeWidth, StrokeCap.Round)
            }
        }
    }
}

private const val MIN_STROKE_WIDTH = 0.5f
private const val HIGHLIGHTER_ALPHA = 0.4f
private const val SHAPE_CORNER = 4f
private const val ARROW_HEAD_SCALE = 5f
private const val ARROW_HEAD_ANGLE = 0.5f
