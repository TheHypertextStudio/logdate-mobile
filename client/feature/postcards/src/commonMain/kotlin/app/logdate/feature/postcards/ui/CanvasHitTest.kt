package app.logdate.feature.postcards.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import app.logdate.feature.postcards.model.CanvasElement
import kotlin.math.PI
import kotlin.math.abs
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

/** Whether the canvas position [point] is on [element]. */
internal fun CanvasPainter.isOn(
    element: CanvasElement,
    point: Offset,
): Boolean {
    val size = size(element)
    val transform = element.transform
    val fromCenter = point - Offset(transform.x + size.width / 2, transform.y + size.height / 2)
    val radians = -transform.rotation * PI.toFloat() / 180f
    val x = fromCenter.x * cos(radians) - fromCenter.y * sin(radians)
    val y = fromCenter.x * sin(radians) + fromCenter.y * cos(radians)
    return abs(x) <= size.width * transform.scaleX / 2 && abs(y) <= size.height * transform.scaleY / 2
}
