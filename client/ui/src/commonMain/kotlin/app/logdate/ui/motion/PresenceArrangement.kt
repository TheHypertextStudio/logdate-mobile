package app.logdate.ui.motion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Stable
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
 * back on the last frame of its exit. Here a child's gap grows with the child: it is a fraction of the spacing equal
 * to how much of the spacing the child already fills, and once the child is at least as large as the spacing it
 * gets the whole gap. The total always equals `spacedBy`'s whenever no child is smaller than the spacing, so a
 * settled layout is identical.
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

private data class GrowingGap(
    val space: Dp,
    val horizontalAlignment: Alignment.Horizontal?,
    val verticalAlignment: Alignment.Vertical?,
) : Arrangement.HorizontalOrVertical {
    override val spacing: Dp = space

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        layoutDirection: LayoutDirection,
        outPositions: IntArray,
    ) {
        if (sizes.isEmpty()) return
        val gapPx = space.roundToPx()
        val reversed = layoutDirection == LayoutDirection.Rtl
        if (!reversed) {
            place(sizes, gapPx, outPositions)
        } else {
            // Lay out from the end so the first child sits at the right edge, as spacedBy does.
            val mirroredSizes = sizes.reversedArray()
            val mirrored = IntArray(sizes.size)
            place(mirroredSizes, gapPx, mirrored)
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
        if (sizes.isEmpty()) return
        place(sizes, space.roundToPx(), outPositions)
        val occupied = outPositions.indices.maxOf { outPositions[it] + sizes[it] }
        val offset = verticalAlignment?.align(occupied, totalSize) ?: 0
        for (i in outPositions.indices) outPositions[i] += offset
    }
}

private fun place(
    sizes: IntArray,
    gapPx: Int,
    outPositions: IntArray,
) {
    var position = 0f
    var largestSoFar = 0f
    sizes.forEachIndexed { index, size ->
        val fill = if (gapPx <= 0) 1f else min(1f, size.toFloat() / gapPx)
        if (index > 0) position += gapPx * min(fill, largestSoFar)
        outPositions[index] = position.roundToInt()
        position += size
        largestSoFar = max(largestSoFar, fill)
    }
}
