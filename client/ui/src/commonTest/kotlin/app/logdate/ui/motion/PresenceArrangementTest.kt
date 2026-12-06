package app.logdate.ui.motion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertContentEquals

class PresenceArrangementTest {
    private val density = Density(1f)
    private val growing = PresenceArrangement.spacedBy(8.dp)

    private fun vertical(
        arrangement: Arrangement.Vertical,
        vararg sizes: Int,
    ): IntArray {
        val out = IntArray(sizes.size)
        with(arrangement) { density.arrange(1000, sizes, out) }
        return out
    }

    private fun horizontal(
        arrangement: Arrangement.Horizontal,
        direction: LayoutDirection,
        vararg sizes: Int,
    ): IntArray {
        val out = IntArray(sizes.size)
        with(arrangement) { density.arrange(100, sizes, direction, out) }
        return out
    }

    @Test
    fun settledChildrenMatchSpacedBy() {
        assertContentEquals(vertical(Arrangement.spacedBy(8.dp), 20, 30, 40), vertical(growing, 20, 30, 40))
        assertContentEquals(
            horizontal(Arrangement.spacedBy(8.dp), LayoutDirection.Rtl, 20, 30),
            horizontal(growing, LayoutDirection.Rtl, 20, 30),
        )
    }

    @Test
    fun anEnteringChildBetweenOthersAddsNoGapOnItsFirstFrame() {
        // Before it enters, the last child sits at 20 + 8. On the entering child's first frame it must not move.
        assertContentEquals(intArrayOf(0, 20, 28), vertical(growing, 20, 0, 30))
        assertContentEquals(intArrayOf(0, 24, 36), vertical(growing, 20, 4, 30))
        assertContentEquals(intArrayOf(0, 28, 44), vertical(growing, 20, 8, 30))
    }

    @Test
    fun anEnteringFirstOrLastChildGrowsItsOnlyGap() {
        assertContentEquals(intArrayOf(0, 0), vertical(growing, 0, 30))
        assertContentEquals(intArrayOf(0, 8), vertical(growing, 4, 30))
        assertContentEquals(intArrayOf(0, 30), vertical(growing, 30, 0))
        assertContentEquals(intArrayOf(0, 34), vertical(growing, 30, 4))
    }

    @Test
    fun aChildThatHoldsStillBelowTheSpacingKeepsTheWholeGap() {
        // A divider or a small dot is not entering: its gaps match spacedBy, now and on later layouts.
        val spacedBy = vertical(Arrangement.spacedBy(8.dp), 20, 1, 30)
        assertContentEquals(spacedBy, vertical(growing, 20, 1, 30))
        assertContentEquals(spacedBy, vertical(growing, 20, 1, 30))
        // A sibling arriving doesn't make the divider look like it is entering.
        assertContentEquals(intArrayOf(0, 28, 37, 67), vertical(growing, 20, 1, 30, 0))
    }
}
