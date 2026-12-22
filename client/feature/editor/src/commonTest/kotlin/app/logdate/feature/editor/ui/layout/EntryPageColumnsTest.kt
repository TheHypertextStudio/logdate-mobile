package app.logdate.feature.editor.ui.layout

import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EntryPageColumnsTest {
    @Test
    fun `phone keeps one column`() {
        assertNull(entryPageColumns(412.dp, 915.dp, FoldableLayoutInfo(), hasEarlierNotes = true))
    }

    @Test
    fun `wide page with nothing earlier keeps one centered column`() {
        assertNull(entryPageColumns(1280.dp, 800.dp, FoldableLayoutInfo(), hasEarlierNotes = false))
    }

    @Test
    fun `wide page centers both columns`() {
        val columns = assertNotNull(entryPageColumns(1440.dp, 900.dp, FoldableLayoutInfo(), hasEarlierNotes = true))

        assertEquals(columns.leftPane.left, 1440.dp - columns.rightPane.right)
        assertEquals(columns.leftPane.right, columns.rightPane.left)
    }

    @Test
    fun `book uses its fold with nothing earlier`() {
        val columns = assertNotNull(entryPageColumns(884.dp, 760.dp, fold(vertical = true, separating = true), hasEarlierNotes = false))

        assertEquals(442.dp, columns.rightPane.left)
    }

    @Test
    fun `flat foldable has the same columns as when it starts to close`() {
        val flat = assertNotNull(entryPageColumns(884.dp, 760.dp, fold(vertical = true, separating = false), hasEarlierNotes = true))
        val book = assertNotNull(entryPageColumns(884.dp, 760.dp, fold(vertical = true, separating = true), hasEarlierNotes = true))

        assertEquals(book.leftPane, flat.leftPane)
        assertEquals(book.rightPane, flat.rightPane)
    }

    @Test
    fun `half folded on a table keeps one column`() {
        assertNull(entryPageColumns(900.dp, 884.dp, fold(vertical = false, separating = true), hasEarlierNotes = true))
    }

    private fun fold(
        vertical: Boolean,
        separating: Boolean,
    ) = FoldableLayoutInfo(
        isFoldable = true,
        hinge =
            FoldableHingeInfo(
                orientation = if (vertical) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                state = if (separating) FoldableHingeState.HalfOpened else FoldableHingeState.Flat,
                occlusionType = FoldableOcclusionType.None,
                bounds =
                    if (vertical) {
                        FoldableHingeBounds(442.dp, 0.dp, 442.dp, 760.dp, 0.dp, 760.dp)
                    } else {
                        FoldableHingeBounds(0.dp, 442.dp, 900.dp, 442.dp, 900.dp, 0.dp)
                    },
                isSeparating = separating,
            ),
    )
}
