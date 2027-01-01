@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason

/**
 * Owns composition; content responds only to its panel's measured bounds. With [centerLoneFocus] a focus panel that is
 * alone and held to its maximum width sits in the middle, so the room it leaves is the same on both sides.
 */
@Composable
fun AdaptiveWorkspaceLayout(
    modifier: Modifier = Modifier,
    focusConstraints: PanelConstraints = PanelConstraints.Reading,
    browseConstraints: PanelConstraints = PanelConstraints.Browse,
    inspectorConstraints: PanelConstraints = PanelConstraints.Inspector,
    browseOnStart: Boolean = false,
    centerLoneFocus: Boolean = false,
    browse: (@Composable () -> Unit)? = null,
    inspector: (@Composable () -> Unit)? = null,
    focus: @Composable () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val foldable = rememberFoldableLayoutInfo()
    val (origin, originModifier) = rememberWindowOrigin()
    BoxWithConstraints(modifier.then(originModifier), contentAlignment = AbsoluteAlignment.TopLeft) {
        val composition =
            resolveWorkspaceComposition(
                maxWidth,
                maxHeight,
                focusConstraints,
                browseConstraints.takeIf { browse != null },
                inspectorConstraints.takeIf { inspector != null },
                foldable,
                origin,
                browseOnStart,
                direction,
                centerLoneFocus,
            ).aboveNavigation(maxWidth, maxHeight)
        val alone =
            if (composition.focus.x == DpOffset.Zero.x && composition.browse == null && composition.inspector == null) {
                PanelPlacement.EdgeAttached
            } else {
                PanelPlacement.Floating
            }
        // When a detail opens beside the list, the list moves to the browse panel and the detail takes
        // the focus panel. Starting the focus panel afresh, instead of swapping what is inside it, keeps
        // the detail's layout position where it is drawn; reusing the panel on Android left menus and
        // accessibility bounds where the list had been.
        val sides = LocalPanelSideInsets.current
        // Above the navigation bar a lone panel fills the screen, even where its content stays narrow enough to read.
        val fillsScreen =
            LocalWorkspaceOverBar.current && foldable.hinge?.isSeparating != true &&
                composition.browse == null && composition.inspector == null
        val focusSides =
            if (fillsScreen) {
                sides.across(
                    composition.focus,
                    maxWidth,
                )
            } else {
                sides.beside(composition.focus, maxWidth, maxHeight)
            }
        key(browse != null) {
            PositionedPanel(
                composition.focus,
                PanelRole.Focus,
                composition.focus.placementAbove(maxHeight, otherwise = alone),
                focusSides,
                focus,
            )
        }
        @StaticBranch(StaticBranchReason.LayoutStructure)
        composition.browse?.let { bounds ->
            val placement = bounds.placementAbove(maxHeight, otherwise = PanelPlacement.Floating)
            PositionedPanel(bounds, PanelRole.Browse, placement, sides.beside(bounds, maxWidth, maxHeight), browse!!)
        }
        @StaticBranch(StaticBranchReason.LayoutStructure)
        composition.inspector?.let { bounds ->
            val placement = bounds.placementAbove(maxHeight, otherwise = PanelPlacement.Floating)
            PositionedPanel(bounds, PanelRole.Inspector, placement, sides.beside(bounds, maxWidth, maxHeight), inspector!!)
        }
    }
}

@Composable
internal fun PositionedPanel(
    bounds: PanelBounds,
    role: PanelRole,
    placement: PanelPlacement,
    sides: PanelSideInsets,
    content: @Composable () -> Unit,
) {
    Box(Modifier.absoluteOffset { IntOffset(bounds.x.roundToPx(), bounds.y.roundToPx()) }.size(bounds.width, bounds.height)) {
        CompositionLocalProvider(
            LocalPanelLayoutInfo provides PanelLayoutInfo(role, placement, bounds.width, bounds.height),
            LocalPanelSideInsets provides sides,
        ) {
            content()
        }
    }
}
