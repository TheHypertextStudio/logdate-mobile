package app.logdate.ui.workspace

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceListDetailCompositionTest {
    @Test
    fun theListKeepsTheLargerShareAndNothingIsLeftOver() {
        listOf(720.dp, 1000.dp, 1160.dp).forEach { width ->
            val composition = resolveListDetailComposition(width, 700.dp)
            val list = assertNotNull(composition.browse, "Both fit in $width")
            assertTrue(list.width >= composition.focus.width, "$list is smaller than ${composition.focus}")
            assertTrue(composition.focus.width >= 320.dp)
            assertEquals(width - 16.dp, composition.focus.x + composition.focus.width, "More than the gutter is left at the end of $width")
        }
    }

    @Test
    fun theOpenItemNeverGrowsPastAComfortableWidth() {
        assertEquals(560.dp, resolveListDetailComposition(1800.dp, 900.dp).focus.width)
    }

    @Test
    fun aNarrowWindowShowsTheOpenItemAlone() {
        assertNull(resolveListDetailComposition(411.dp, 800.dp).browse)
    }

    @Test
    fun theListStartsOnTheRightWhenReadingRightToLeft() {
        val composition = resolveListDetailComposition(1000.dp, 700.dp, layoutDirection = LayoutDirection.Rtl)
        assertTrue(assertNotNull(composition.browse).x > composition.focus.x)
    }

    @Test
    fun halfFoldedLikeABookEachTakesOneHalf() {
        val fold = fold(FoldableHingeOrientation.Vertical, FoldableHingeBounds(420.dp, 0.dp, 420.dp, 700.dp, 0.dp, 700.dp))
        val composition = resolveListDetailComposition(841.dp, 700.dp, fold)
        val list = assertNotNull(composition.browse)
        assertTrue(list.x + list.width <= 420.dp && composition.focus.x >= 420.dp, "$composition crosses the fold")
    }

    @Test
    fun halfFoldedLikeALaptopTheItemStandsAboveTheList() {
        val fold = fold(FoldableHingeOrientation.Horizontal, FoldableHingeBounds(0.dp, 420.dp, 701.dp, 420.dp, 701.dp, 0.dp))
        val composition = resolveListDetailComposition(701.dp, 841.dp, fold)
        val list = assertNotNull(composition.browse)
        assertTrue(composition.focus.y + composition.focus.height <= 420.dp && list.y >= 420.dp, "$composition crosses the fold")
    }

    private fun fold(
        orientation: FoldableHingeOrientation,
        bounds: FoldableHingeBounds,
    ) = FoldableLayoutInfo(
        true,
        if (orientation == FoldableHingeOrientation.Vertical) FoldablePosture.Book else FoldablePosture.Tabletop,
        FoldableHingeInfo(orientation, FoldableHingeState.HalfOpened, FoldableOcclusionType.None, bounds, isSeparating = true),
    )
}
