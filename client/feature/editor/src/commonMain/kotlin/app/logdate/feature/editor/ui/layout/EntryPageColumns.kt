package app.logdate.feature.editor.ui.layout

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldablePaneBounds
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.platform.rememberSystemReduceMotion

/** The narrowest page that has room for the day beside the entry. */
internal val EntryPageColumnsMinWidth = 840.dp

private val EntryPageColumnsMaxWidth = 1120.dp
private const val EARLIER_COLUMN_FRACTION = 0.42f

/**
 * The page's two columns, earlier today on the left and the entry on the right, or `null` for one column.
 *
 * A half-opened book always splits at its fold. A wide page without a fold uses the same two columns once
 * the day has something to put in the first one, so a lone entry stays centered. A foldable lying flat keeps
 * its columns on the fold, and nothing moves when it starts to close.
 */
internal fun entryPageColumns(
    width: Dp,
    height: Dp,
    fold: FoldableLayoutInfo,
    hasEarlierNotes: Boolean,
): FoldableSplitLayout.Vertical? =
    when (val split = calculateFoldableSplitLayout(width, height, fold, minPaneWidth = 280.dp)) {
        is FoldableSplitLayout.Vertical -> split
        is FoldableSplitLayout.Horizontal -> null
        FoldableSplitLayout.None -> if (hasEarlierNotes && width >= EntryPageColumnsMinWidth) wideColumns(width, height, fold) else null
    }

/** How the entry moves aside when earlier today loads after it. */
@Composable
internal fun <T> entryPageColumnsMotion(): FiniteAnimationSpec<T> {
    val reduceMotion by rememberSystemReduceMotion()
    return if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()
}

private fun wideColumns(
    width: Dp,
    height: Dp,
    fold: FoldableLayoutInfo,
): FoldableSplitLayout.Vertical {
    val total = minOf(width, EntryPageColumnsMaxWidth)
    val start = (width - total) / 2
    val end = start + total
    val flatFold =
        fold.hinge
            ?.takeIf { it.orientation == FoldableHingeOrientation.Vertical }
            ?.bounds
            ?.takeIf { it.left - start >= 280.dp && end - it.right >= 280.dp }
    val middle = start + total * EARLIER_COLUMN_FRACTION
    val hinge = flatFold ?: FoldableHingeBounds(middle, 0.dp, middle, height, 0.dp, height)
    return FoldableSplitLayout.Vertical(
        leftPane = FoldablePaneBounds(start, 0.dp, hinge.left, height, hinge.left - start, height),
        rightPane = FoldablePaneBounds(hinge.right, 0.dp, end, height, end - hinge.right, height),
        hingeBounds = hinge,
    )
}
