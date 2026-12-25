package app.logdate.feature.postcards.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.ElementSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The four corners of [element] on the canvas after its transform, clockwise from its own top left. */
internal fun CanvasPainter.corners(element: CanvasElement): List<Offset> {
    val size = size(element)
    val transform = element.transform
    val center = Offset(transform.x + size.width / 2, transform.y + size.height / 2)
    val halfWidth = size.width * transform.scaleX / 2
    val halfHeight = size.height * transform.scaleY / 2
    val radians = transform.rotation * PI.toFloat() / 180f
    return listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (horizontal, vertical) ->
        val x = horizontal * halfWidth
        val y = vertical * halfHeight
        center + Offset(x * cos(radians) - y * sin(radians), x * sin(radians) + y * cos(radians))
    }
}

/** Whether the canvas position [point] is on [element], or within [reach] of it. */
internal fun CanvasPainter.isOn(
    element: CanvasElement,
    point: Offset,
    reach: Float = 0f,
): Boolean {
    val size = size(element)
    val local = element.toLocal(point, size)
    return local.x in -reach..(size.width + reach) && local.y in -reach..(size.height + reach)
}

/** Whether an eraser [reach] wide at [point] touches the line of a stroke, or any part of another item. */
internal fun CanvasPainter.isTouchedByEraser(
    element: CanvasElement,
    point: Offset,
    reach: Float,
): Boolean {
    if (element !is CanvasElement.Ink) return isOn(element, point, reach)
    val local = element.toLocal(point, size(element))
    val near = reach + element.strokeWidth / 2
    return element.points.zipWithNext().any { (from, to) -> local.distanceTo(Offset(from.x, from.y), Offset(to.x, to.y)) <= near }
}

/** [point] as seen from this element's own top left corner, before it was turned and scaled. */
private fun CanvasElement.toLocal(
    point: Offset,
    size: ElementSize,
): Offset {
    val center = Offset(size.width / 2, size.height / 2)
    val fromCenter = point - Offset(transform.x, transform.y) - center
    val radians = -transform.rotation * PI.toFloat() / 180f
    val x = fromCenter.x * cos(radians) - fromCenter.y * sin(radians)
    val y = fromCenter.x * sin(radians) + fromCenter.y * cos(radians)
    return center + Offset(x / transform.scaleX, y / transform.scaleY)
}

/** How far this is from the line between [from] and [to]. */
private fun Offset.distanceTo(
    from: Offset,
    to: Offset,
): Float {
    val line = to - from
    val along = this - from
    val length = line.getDistanceSquared()
    val share = if (length == 0f) 0f else ((along.x * line.x + along.y * line.y) / length).coerceIn(0f, 1f)
    return (along - line * share).getDistance()
}
