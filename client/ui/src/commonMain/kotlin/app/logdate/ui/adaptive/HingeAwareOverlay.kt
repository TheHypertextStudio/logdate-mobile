@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.foldable.relativeTo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason

/**
 * Constrains a single blocking overlay — a lock screen card, an update banner, or a blocking
 * dialog — so it lands fully inside one physical pane of a folded device instead of straddling a
 * separating hinge.
 *
 * Unlike [FoldableBookLayout] and [FoldableTabletopLayout], this is not a two-pane splitter: there
 * is exactly one piece of [content]. On a separating vertical hinge the content area is pinned to
 * the left physical pane; on a separating horizontal hinge it is pinned to the top physical pane.
 * When no separating hinge is present the overlay keeps the caller's existing layout: full-window
 * content (such as a lock screen) sets [fillMaxSizeWhenFlat] to true so it stays centered in the
 * whole window, while an inline banner sets it to false so it keeps its intrinsic size and the
 * caller's alignment. [content] is positioned within the resolved area according to [alignment].
 *
 * The container itself draws nothing and registers no pointer input, so empty regions do not block
 * interaction with composables drawn beneath it.
 */
@Composable
fun HingeAwareOverlay(
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    fillMaxSizeWhenFlat: Boolean = true,
    foldableLayoutInfo: FoldableLayoutInfo = rememberFoldableLayoutInfo(),
    content: @Composable BoxScope.() -> Unit,
) {
    val hinge = foldableLayoutInfo.hinge
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (hinge == null || !hinge.isSeparating) {
        // No separating hinge: there is no pane to pin to, so keep the caller's intrinsic layout
        // instead of forcing a full-window container that would override the caller's alignment.
        Box(
            modifier = if (fillMaxSizeWhenFlat) modifier.fillMaxSize() else modifier,
            contentAlignment = alignment,
            content = content,
        )
        return
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val splitLayout =
            calculateFoldableSplitLayout(
                containerWidth = maxWidth,
                containerHeight = maxHeight,
                layoutInfo = foldableLayoutInfo,
            )

        val paneModifier =
            when (splitLayout) {
                is FoldableSplitLayout.Vertical -> {
                    Modifier
                        .width(splitLayout.leftPane.width)
                        .fillMaxHeight()
                }

                is FoldableSplitLayout.Horizontal -> {
                    Modifier
                        .fillMaxWidth()
                        .height(splitLayout.topPane.height)
                }

                FoldableSplitLayout.None -> {
                    Modifier.fillMaxSize()
                }
            }

        Box(
            modifier = paneModifier,
            contentAlignment = alignment,
            content = content,
        )
    }
}

/**
 * Places a floating bar at the bottom center of the space it fills, inside one half of a screen that
 * is folded like a book.
 *
 * The bar goes in the wider half, and in the right half when both are equal, so it never crosses the
 * fold. Folded like a laptop, the bottom of the screen is already clear of the fold. The hinge is
 * measured from this container's own corner, so it holds beside a navigation rail or below an app bar.
 *
 * Draws nothing itself and takes no touches outside [content].
 */
@Composable
fun HingeAwareBottomBar(
    modifier: Modifier = Modifier,
    foldableLayoutInfo: FoldableLayoutInfo = rememberFoldableLayoutInfo(),
    content: @Composable BoxScope.() -> Unit,
) {
    val (origin, originModifier) = rememberWindowOrigin()
    BoxWithConstraints(modifier.fillMaxSize().then(originModifier)) {
        val split =
            calculateFoldableSplitLayout(
                containerWidth = maxWidth,
                containerHeight = maxHeight,
                layoutInfo = foldableLayoutInfo.relativeTo(origin),
                minPaneWidth = MIN_BAR_PANE_WIDTH,
            )
        val pane =
            (split as? FoldableSplitLayout.Vertical)?.let { halves ->
                if (halves.leftPane.width > halves.rightPane.width) halves.leftPane else halves.rightPane
            }
        Box(
            modifier =
                Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset(x = pane?.left ?: 0.dp)
                    .width(pane?.width ?: maxWidth)
                    .fillMaxHeight(),
            contentAlignment = Alignment.BottomCenter,
            content = content,
        )
    }
}

/** Narrower than this, a half is a sliver beside the fold and the bar uses the whole width. */
private val MIN_BAR_PANE_WIDTH = 160.dp
