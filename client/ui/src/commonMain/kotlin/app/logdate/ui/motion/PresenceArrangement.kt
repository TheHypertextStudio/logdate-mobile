package app.logdate.ui.motion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * `Arrangement.spacedBy` for rows and columns whose children come and go through [Presence] or [ContentSwap].
 *
 * `Arrangement.spacedBy` puts a full gap beside a child from its first frame to its last, even while that child is
 * zero pixels tall. So when a child starts entering, everything after it jumps by the gap on frame one, and jumps
 * back on the last frame of its exit. Here a child that is growing or shrinking below the spacing gets a fraction
 * of the gap equal to how much of the spacing it already fills. A child at least as large as the spacing, or one
 * whose size held still since the last layout (a divider, a small dot), gets the whole gap, so a settled layout is
 * identical to `spacedBy`'s. A zero-sized child gets no gap.
 *
 * A gap belongs to the larger of its two neighbours seen so far, which keeps a single entering child's gap
 * continuous whether it is first, last, or between two others.
 */
object PresenceArrangement {
    @Stable
    fun spacedBy(space: Dp): Arrangement.HorizontalOrVertical = GrowingGap(space, null, null)

    @Stable
    fun spacedBy(
        space: Dp,
        alignment: Alignment.Horizontal,
    ): Arrangement.Horizontal = GrowingGap(space, alignment, null)

    @Stable
    fun spacedBy(
        space: Dp,
        alignment: Alignment.Vertical,
    ): Arrangement.Vertical = GrowingGap(space, null, alignment)
}

/**
 * Counts finished [Presence] animations. [GrowingGap] reads it while it arranges, so each finished animation
 * runs one more layout of every spaced row and column, which is when a thin child gets its whole gap back.
 */
internal object PresenceSettles {
    private val generation = mutableIntStateOf(0)

    fun settled() {
        generation.intValue += 1
    }

    /** Read during layout so the layout runs again when an animation ends. */
    fun observe(): Int = generation.intValue
}

private data class GrowingGap(
    val space: Dp,
    val horizontalAlignment: Alignment.Horizontal?,
    val verticalAlignment: Alignment.Vertical?,
) : Arrangement.HorizontalOrVertical {
    override val spacing: Dp = space

    /** Child sizes from the previous layout, to tell a child that is animating from one that is simply small. */
    private var previousSizes: IntArray? = null

    private fun fills(
        sizes: IntArray,
        gapPx: Int,
    ): FloatArray {
        val previous = previousSizes
        val fills =
            FloatArray(sizes.size) { index ->
                val size = sizes[index]
                val still = previous == null || previous.size != sizes.size || previous[index] == size
                when {
                    size <= 0 -> 0f
                    gapPx <= 0 || size >= gapPx || still -> 1f
                    else -> size.toFloat() / gapPx
                }
            }
        previousSizes = sizes.copyOf()
        return fills
    }

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        layoutDirection: LayoutDirection,
        outPositions: IntArray,
    ) {
        PresenceSettles.observe()
        if (sizes.isEmpty()) return
        val gapPx = space.roundToPx()
        val reversed = layoutDirection == LayoutDirection.Rtl
        val fills = fills(sizes, gapPx)
        if (!reversed) {
            place(sizes, fills, gapPx, outPositions)
        } else {
            // Lay out from the end so the first child sits at the right edge, as spacedBy does.
            val mirroredSizes = sizes.reversedArray()
            val mirrored = IntArray(sizes.size)
            place(mirroredSizes, fills.reversedArray(), gapPx, mirrored)
            for (i in sizes.indices) outPositions[i] = mirrored[sizes.size - 1 - i]
        }
        val occupied = outPositions.indices.maxOf { outPositions[it] + sizes[it] }
        val offset = (horizontalAlignment ?: Alignment.Start).align(occupied, totalSize, layoutDirection)
        for (i in outPositions.indices) outPositions[i] += offset
    }

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        outPositions: IntArray,
    ) {
        PresenceSettles.observe()
        if (sizes.isEmpty()) return
        val gapPx = space.roundToPx()
        place(sizes, fills(sizes, gapPx), gapPx, outPositions)
        val occupied = outPositions.indices.maxOf { outPositions[it] + sizes[it] }
        val offset = verticalAlignment?.align(occupied, totalSize) ?: 0
        for (i in outPositions.indices) outPositions[i] += offset
    }
}

private fun place(
    sizes: IntArray,
    fills: FloatArray,
    gapPx: Int,
    outPositions: IntArray,
) {
    var position = 0f
    var largestSoFar = 0f
    sizes.forEachIndexed { index, size ->
        val fill = fills[index]
        if (index > 0) position += gapPx * min(fill, largestSoFar)
        outPositions[index] = position.roundToInt()
        position += size
        largestSoFar = max(largestSoFar, fill)
    }
}
