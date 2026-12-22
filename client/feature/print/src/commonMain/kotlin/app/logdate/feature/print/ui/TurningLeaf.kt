@file:Suppress("ktlint:standard:filename")

package app.logdate.feature.print.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A narrow upright piece of a leaf while it is turned, seen from straight above the book.
 *
 * @property from Where it starts, across the leaf from the spine, as a share of the leaf's width.
 * @property to Where it ends on the leaf.
 * @property x Where [from] lies now: 0 at the spine, 1 at the right edge of the book and -1 at the left.
 * @property endX Where [to] lies now.
 * @property height How far above the book its middle is, in leaf widths.
 * @property slope How steep it stands: 0 lies flat, 1 stands upright.
 */
internal class LeafStrip(
    val from: Float,
    val to: Float,
    val x: Float,
    val endX: Float,
    val height: Float,
    val slope: Float,
) {
    /** Whether the side that was up before the turn can still be seen here. */
    val showsFront: Boolean get() = endX >= x
}

/**
 * Bends a leaf over from the right side of a book to the left.
 *
 * Paper follows the finger at its loose edge and lags behind at the spine. A cover is stiff, so it turns in one piece.
 *
 * @param turn how far it has turned, from 0 to 1
 * @return the strips in the order they have to be drawn, lowest first
 */
internal fun turningLeaf(
    turn: Float,
    isStiff: Boolean,
): List<LeafStrip> {
    val count = if (isStiff) 1 else STRIPS
    val lag = if (isStiff) 0f else LAG
    var x = 0f
    var height = 0f
    return List(count) { index ->
        val from = index / count.toFloat()
        val to = (index + 1) / count.toFloat()
        val angle = PI.toFloat() * eased(turn * (1 + lag) - lag * (1 - (from + to) / 2))
        val endX = x + cos(angle) / count
        val endHeight = height + sin(angle) / count
        LeafStrip(from, to, x, endX, (height + endHeight) / 2, sin(angle)).also {
            x = endX
            height = endHeight
        }
    }.sortedBy { it.height }
}

private fun eased(share: Float): Float = share.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private const val STRIPS = 28
private const val LAG = 0.38f
