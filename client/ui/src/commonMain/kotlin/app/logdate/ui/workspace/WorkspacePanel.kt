@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import app.logdate.ui.theme.workspaceContent

private val LocalPanelFramed = staticCompositionLocalOf { false }

enum class PanelContainment { Working, Collection }

val LocalWorkspaceHosted = staticCompositionLocalOf { false }

/** Whether the workspace has its navigation in a bar below the panels, rather than in a rail beside them. */
internal val LocalWorkspaceOverBar = staticCompositionLocalOf { false }

/** Uncovered system bottom-bar clearance for scrollable lists and floating bottom overlays. */
val LocalWorkspaceBottomInset = compositionLocalOf { 0.dp }

/** Whether the phone workspace chrome (app bar and bottom navigation) is currently hidden. */
internal val LocalWorkspaceChromeHidden = compositionLocalOf { false }

/** This composition, run to the sides and down to the navigation bar when there is one below the panels. */
@Composable
@ReadOnlyComposable
internal fun WorkspaceComposition.aboveNavigation(
    width: Dp,
    height: Dp,
): WorkspaceComposition = if (LocalWorkspaceOverBar.current) toEdgesAboveBar(width, height) else this

/** A panel that reaches the navigation bar is attached to it. Without a bar, or short of it, the panel is [otherwise]. */
@Composable
@ReadOnlyComposable
internal fun PanelBounds.placementAbove(
    height: Dp,
    otherwise: PanelPlacement,
): PanelPlacement =
    when {
        !LocalWorkspaceOverBar.current -> otherwise
        y + this.height >= height -> PanelPlacement.EdgeAttached
        else -> PanelPlacement.Floating
    }

/**
 * The room a cutout, the system's bars or its buttons take beside a panel at the edge of the screen. The panel's
 * surface covers it and its content stays clear of it. Home's own bars cover the [top] and the [bottom], so only a page
 * without them has any there.
 */
internal data class PanelSideInsets(
    val left: Dp = 0.dp,
    val right: Dp = 0.dp,
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
) {
    /** What is left of these for a panel at [bounds] in a space [width] wide and [height] tall. */
    fun beside(
        bounds: PanelBounds,
        width: Dp,
        height: Dp,
    ) = PanelSideInsets(
        left = if (bounds.x <= 0.dp) left else 0.dp,
        right = if (bounds.x + bounds.width >= width) right else 0.dp,
        top = if (bounds.y <= 0.dp) top else 0.dp,
        bottom = if (bounds.y + bounds.height >= height) bottom else 0.dp,
    )

    /** These with the room around a lone panel at [bounds], so its surface fills a space [width] wide. */
    fun across(
        bounds: PanelBounds,
        width: Dp,
    ) = copy(
        left = left + bounds.x.coerceAtLeast(0.dp),
        right = right + (width - bounds.x - bounds.width).coerceAtLeast(0.dp),
    )
}

internal val LocalPanelSideInsets = compositionLocalOf { PanelSideInsets() }

/** Draws this past its place by [insets], and up to the top of the screen when it is behind the app bar. */
private fun Modifier.reachInto(
    insets: PanelSideInsets,
    backdrop: WorkspaceBackdrop?,
): Modifier =
    layout { measurable, constraints ->
        val left = insets.left.roundToPx()
        val right = insets.right.roundToPx()
        val top = backdrop?.run { reach(systemTop.roundToPx()) } ?: insets.top.roundToPx()
        val bottom = insets.bottom.roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = left + right, vertical = top + bottom))
        layout((placeable.width - left - right).coerceAtLeast(0), (placeable.height - top - bottom).coerceAtLeast(0)) {
            placeable.place(-left, -top)
        }
    }

val LocalPanelLayoutInfo = staticCompositionLocalOf<PanelLayoutInfo?> { null }

/** Contained controls inherit the canvas; only an overlapping sticky bar needs a backdrop. */
@Composable
fun Modifier.workspaceControlBackdrop(raised: Boolean): Modifier =
    if (raised) background(MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised)) else this

fun panelShape(
    base: CornerBasedShape,
    placement: PanelPlacement,
    flattenTop: Boolean = false,
): CornerBasedShape =
    when (placement) {
        PanelPlacement.Floating -> {
            base
        }

        PanelPlacement.EdgeAttached -> {
            if (flattenTop) {
                base.copy(
                    topStart = CornerSize(0.dp),
                    topEnd = CornerSize(0.dp),
                    bottomStart = CornerSize(0.dp),
                    bottomEnd = CornerSize(0.dp),
                )
            } else {
                base.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
            }
        }

        PanelPlacement.Lower -> {
            base.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
        }

        PanelPlacement.Upper -> {
            base.copy(topStart = CornerSize(0.dp), topEnd = CornerSize(0.dp))
        }

        PanelPlacement.Backdrop -> {
            base.copy(all = CornerSize(0.dp))
        }
    }

/**
 * A panel's surface and the measured bounds its [content] lays out in.
 *
 * @param scrollsBehindGestureBar Lets [content] run to the bottom of the screen where the panel does. Its scrolling
 *   container then adds [LocalWorkspaceBottomInset] to its bottom padding, so the last item stops above the bar.
 */
@Composable
fun WorkspacePanel(
    modifier: Modifier = Modifier,
    role: PanelRole = LocalPanelLayoutInfo.current?.role ?: PanelRole.Focus,
    placement: PanelPlacement = LocalPanelLayoutInfo.current?.placement ?: PanelPlacement.EdgeAttached,
    containment: PanelContainment = PanelContainment.Working,
    scrollsBehindGestureBar: Boolean = false,
    content: @Composable (PanelLayoutInfo) -> Unit,
) {
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (LocalPanelFramed.current) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            content(PanelLayoutInfo(role, placement, maxWidth, maxHeight))
        }
        return
    }
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (containment == PanelContainment.Collection) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val info = PanelLayoutInfo(role, placement, maxWidth, maxHeight)
            CompositionLocalProvider(LocalPanelLayoutInfo provides info, LocalPanelFramed provides true) { content(info) }
        }
        return
    }
    val chromeHidden = LocalWorkspaceChromeHidden.current
    val reduceMotion = rememberSystemReduceMotion().value
    val sides = LocalPanelSideInsets.current
    val reachesTop = chromeHidden || sides.top > 0.dp
    val topCorner by animateDpAsState(
        targetValue = if (reachesTop && placement == PanelPlacement.EdgeAttached) 0.dp else 28.dp,
        animationSpec = navigationMotion(reduceMotion),
        label = "workspacePanelTopCorner",
    )
    val shape =
        if (placement == PanelPlacement.EdgeAttached) {
            RoundedCornerShape(topStart = topCorner, topEnd = topCorner, bottomStart = 0.dp, bottomEnd = 0.dp)
        } else {
            panelShape(MaterialTheme.shapes.extraLarge, placement)
        }
    val behind = placement == PanelPlacement.Backdrop
    // A backdrop's content fills the screen too. It keeps its own controls clear with [LocalSupportingOverlap].
    val contentSides = if (behind) PanelSideInsets() else sides
    val scrolledBottom = if (scrollsBehindGestureBar) contentSides.bottom else 0.dp
    Surface(
        modifier = modifier.reachInto(sides, LocalWorkspaceBackdrop.current.takeIf { behind }),
        shape = shape,
        color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Panel),
        contentColor = MaterialTheme.colorScheme.workspaceContent(WorkspaceSurface.Panel),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .absolutePadding(
                    left = contentSides.left,
                    top = contentSides.top,
                    right = contentSides.right,
                    bottom = contentSides.bottom - scrolledBottom,
                ),
        ) {
            val info = PanelLayoutInfo(role, placement, maxWidth, maxHeight)
            CompositionLocalProvider(
                LocalPanelLayoutInfo provides info,
                LocalPanelFramed provides true,
                LocalPanelSideInsets provides PanelSideInsets(),
                LocalWorkspaceBottomInset provides LocalWorkspaceBottomInset.current + scrolledBottom,
            ) { content(info) }
        }
    }
}

enum class PanelHeaderRole { Context, Destination }

/**
 * A panel's title with its [subtitle], and [actions] after them. [navigation] is the button that leaves the
 * panel for the one before it. It leads the title, and shares a row with the actions above the title when
 * the panel is too narrow, or the text too large, for them to stand side by side.
 */
@Composable
fun PanelHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    role: PanelHeaderRole = PanelHeaderRole.Context,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // A button's touch target reaches past its icon, so it needs less room before it than text does.
    val start = if (navigation == null) Spacing.lg else Spacing.xs
    BoxWithConstraints(modifier.padding(start = start, top = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg)) {
        val stacked = maxWidth < 320.dp || LocalDensity.current.fontScale >= 1.5f
        val text: @Composable () -> Unit = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(
                    title,
                    style =
                        if (role ==
                            PanelHeaderRole.Destination
                        ) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                    modifier = Modifier.headingText(),
                )
                Presence(value = subtitle) { shown ->
                    Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (stacked && navigation != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    navigation()
                    Spacer(Modifier.weight(1f))
                    actions()
                }
                Box(Modifier.padding(start = Spacing.lg - start)) { text() }
            }
        } else if (navigation != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                navigation()
                // The first line of the title lines up with the button's icon.
                Column(Modifier.weight(1f).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) { text() }
                actions()
            }
        } else if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                text()
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), content = actions)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Column(Modifier.weight(1f)) { text() }
                actions()
            }
        }
    }
}

@Composable
fun PanelGroup(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) {
    val meaning = if (selected) WorkspaceSurface.Selected else WorkspaceSurface.Group
    Surface(
        modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.workspaceContainer(meaning),
        contentColor = MaterialTheme.colorScheme.workspaceContent(meaning),
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) { content() }
    }
}
