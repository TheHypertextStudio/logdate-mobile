@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer

/** What a screen is showing beside, so it knows whether it has the window to itself. */
enum class WorkspacePane {
    /** On its own, whatever the size of the window. */
    Alone,

    /** The list, with one of its items open beside it. */
    List,

    /** The open item, beside the list it was opened from. */
    Detail,
}

/** Which side of a list and its open item a screen is drawn on. */
val LocalWorkspacePane = staticCompositionLocalOf { WorkspacePane.Alone }

/**
 * A [list] that makes room for one of its items when it is opened.
 *
 * With nothing open the list has all the room. With an item open the list takes the larger share at
 * the start and [detail] takes the rest. On a half-folded device each takes one half: the list the
 * starting half or the lower one, and the item the other. The list stays mounted throughout, so it
 * keeps its place.
 *
 * Where both don't fit, the open item takes the list's place.
 */
@Composable
fun WorkspaceListDetailLayout(
    detail: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    listConstraints: PanelConstraints = PanelConstraints.Visual,
    list: @Composable () -> Unit,
) {
    val foldable = rememberFoldableLayoutInfo()
    val (origin, originModifier) = rememberWindowOrigin()
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(modifier.fillMaxSize().then(originModifier), contentAlignment = AbsoluteAlignment.TopLeft) {
        val open = resolveListDetailComposition(maxWidth, maxHeight, foldable, origin, direction).aboveNavigation(maxWidth, maxHeight)
        val alone =
            resolveWorkspaceComposition(maxWidth, maxHeight, listConstraints, null, null, foldable, origin, true, direction)
                .aboveNavigation(maxWidth, maxHeight)
        // Half folded, the list stays on its own half, so opening an item never moves it over the fold.
        val listBounds = open.browse?.takeIf { detail != null || foldable.hinge?.isSeparating == true } ?: alone.focus
        val sides = LocalPanelSideInsets.current
        val placement =
            listBounds.placementAbove(
                maxHeight,
                otherwise = if (listBounds.x == 0.dp) PanelPlacement.EdgeAttached else PanelPlacement.Floating,
            )
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (detail == null || open.browse != null) {
            val role = if (detail == null) PanelRole.Focus else PanelRole.Browse
            PositionedPanel(listBounds, role, placement, sides.beside(listBounds, maxWidth, maxHeight)) {
                CompositionLocalProvider(
                    LocalWorkspacePane provides if (detail == null) WorkspacePane.Alone else WorkspacePane.List,
                    content = list,
                )
            }
        }
        val detailPlacement = open.focus.placementAbove(maxHeight, otherwise = PanelPlacement.Floating)
        val detailSides = sides.beside(open.focus, maxWidth, maxHeight)
        Presence(value = detail, modifier = Modifier.fillMaxSize(), axis = PresenceAxis.Fade) { shown ->
            Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
                PositionedPanel(open.focus, PanelRole.Focus, detailPlacement, detailSides) {
                    CompositionLocalProvider(LocalWorkspacePane provides WorkspacePane.Detail, content = shown)
                }
            }
        }
    }
}

/**
 * A page that uses both halves of a half-folded device, and is [whole] on any other.
 *
 * Half folded, [focus] takes the upright half or the ending one and [companion] the other, so nothing
 * sits on the fold.
 *
 * @param enabled turn off for a page that has been given only part of the window.
 */
@Composable
fun HalfFoldedLayout(
    focus: @Composable () -> Unit,
    companion: @Composable () -> Unit,
    enabled: Boolean = true,
    whole: @Composable () -> Unit,
) {
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (rememberFoldableLayoutInfo().hinge?.isSeparating == true && enabled) {
        AdaptiveWorkspaceLayout(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Canvas))
                .windowInsetsPadding(WindowInsets.safeDrawing),
            focusConstraints = PanelConstraints.Browse.copy(maximumWidth = null),
            browse = companion,
            focus = focus,
        )
    } else {
        whole()
    }
}

/** Where [WorkspaceListDetailLayout] puts the list (`browse`) and the open item (`focus`). */
fun resolveListDetailComposition(
    width: Dp,
    height: Dp,
    foldable: FoldableLayoutInfo = FoldableLayoutInfo(),
    origin: DpOffset = DpOffset.Zero,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
): WorkspaceComposition {
    val detailWidth = (width * DETAIL_SHARE).coerceIn(PanelConstraints.Reading.minimumWidth, DetailMaxWidth)
    return resolveWorkspaceComposition(
        width = width,
        height = height,
        // The list asks for everything, so the item gets exactly its share.
        focus = PanelConstraints(detailWidth, detailWidth),
        browse = PanelConstraints(PanelConstraints.Browse.minimumWidth, width),
        foldable = foldable,
        origin = origin,
        browseOnStart = true,
        layoutDirection = layoutDirection,
    )
}

private const val DETAIL_SHARE = 0.45f
private val DetailMaxWidth = 560.dp
