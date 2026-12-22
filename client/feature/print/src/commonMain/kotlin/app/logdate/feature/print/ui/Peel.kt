package app.logdate.feature.print.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path

/**
 * How far a sticker has been peeled by a finger that moved [drag] over it.
 *
 * It comes loose at the side the finger moves away from and folds over a straight line, so the loose end keeps
 * up with the finger. Past [OFF_SHARE] nothing holds it any more.
 */
internal class Peel(
    private val size: Size,
    private val drag: Offset,
) {
    private val distance = drag.getDistance()
    private val direction = if (distance > 0f) drag / distance else Offset(1f, 0f)
    private val corners = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height))
    private val start = corners.minOf { it.along(direction) }
    private val length = corners.maxOf { it.along(direction) } - start

    /** How much of it is loose, from 0 to 1. */
    val share: Float = if (length > 0f) (distance / 2 / length).coerceIn(0f, 1f) else 0f

    val isOff: Boolean get() = share >= OFF_SHARE

    /** How far along the drag the fold lies. */
    private val fold = start + distance / 2

    /** The side of the fold that still sticks. */
    fun stuckSide(): Path = halfPlane(from = fold, to = fold + reach)

    /** The side of the fold that has come loose, where it was before. */
    fun looseSide(): Path = halfPlane(from = fold - reach, to = fold)

    /** Turns the loose side over the fold. */
    fun turnedOver(): Matrix {
        val (x, y) = direction
        return Matrix().apply {
            values[Matrix.ScaleX] = 1 - 2 * x * x
            values[Matrix.SkewY] = -2 * x * y
            values[Matrix.SkewX] = -2 * x * y
            values[Matrix.ScaleY] = 1 - 2 * y * y
            values[Matrix.TranslateX] = 2 * fold * x
            values[Matrix.TranslateY] = 2 * fold * y
        }
    }

    private val reach get() = (size.width + size.height) * 2

    private fun halfPlane(
        from: Float,
        to: Float,
    ): Path {
        val across = Offset(-direction.y, direction.x) * reach
        val points = listOf(direction * from + across, direction * to + across, direction * to - across, direction * from - across)
        return Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
    }

    private fun Offset.along(other: Offset): Float = x * other.x + y * other.y

    companion object {
        const val OFF_SHARE = 0.8f
    }
}
