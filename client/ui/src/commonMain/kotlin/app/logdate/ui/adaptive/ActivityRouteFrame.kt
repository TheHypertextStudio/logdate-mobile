@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.adaptive

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.AdaptiveWorkspaceLayout
import app.logdate.ui.workspace.LocalPanelSideInsets
import app.logdate.ui.workspace.LocalWorkspaceHosted
import app.logdate.ui.workspace.LocalWorkspaceOverBar
import app.logdate.ui.workspace.LocalWorkspaceSearchController
import app.logdate.ui.workspace.PanelConstraints
import app.logdate.ui.workspace.PanelSideInsets
import app.logdate.ui.workspace.WorkspaceAppBar
import app.logdate.ui.workspace.WorkspaceSearchHost
import app.logdate.ui.workspace.resolveWorkspaceComposition
import app.logdate.ui.workspace.workspaceNavigationMode

val LocalActivityHosted = staticCompositionLocalOf { false }

object ActivityPanelConstraints {
    internal val LoneFocus = PanelConstraints.Reading.copy(maximumWidth = 960.dp)

    fun relatedBrowse(fontScale: Float) = PanelConstraints(320.dp * fontScale, 400.dp * fontScale, 440.dp * fontScale)

    fun relatedFocus(fontScale: Float) = PanelConstraints(480.dp * fontScale, 720.dp * fontScale, 960.dp)
}

@Composable
fun ActivityRouteFrame(
    composePanels: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalActivityHosted.current || LocalWorkspaceHosted.current) {
        content()
        return
    }
    WorkspaceSearchHost {
        val controller = LocalWorkspaceSearchController.current
        val query = controller?.binding
        val action = controller?.actionBinding
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                // The hosted screen binds and releases its search while on screen, so the header comes and goes with it.
                val header = if (query != null || action != null) (query?.hint ?: action?.title.orEmpty()) to action?.onSearch else null
                Presence(value = header) { (title, onSearch) ->
                    ActivitySearchHeader(
                        title = title,
                        onSearch = onSearch ?: {},
                        related = !composePanels,
                    )
                }
            },
        ) { insets ->
            CompositionLocalProvider(LocalActivityHosted provides true) {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (composePanels) {
                    LonePanel(insets, belowHeader = query != null || action != null, content)
                } else {
                    Box(Modifier.fillMaxSize().padding(insets)) { content() }
                }
            }
        }
    }
}

/**
 * One panel for the whole activity. On a phone its surface fills the screen, behind the status bar and the gesture bar,
 * and its content stays clear of them. Below a header it starts at the header instead. On wider windows it floats, and
 * a window wider than the panel's maximum leaves the same room on both sides of it.
 */
@Composable
private fun LonePanel(
    insets: PaddingValues,
    belowHeader: Boolean,
    content: @Composable () -> Unit,
) {
    val posture = rememberFoldableLayoutInfo().posture
    val direction = LocalLayoutDirection.current
    val reduceMotion by rememberSystemReduceMotion()
    val top by animateDpAsState(
        targetValue = if (belowHeader) 0.dp else insets.calculateTopPadding(),
        animationSpec = if (reduceMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "ActivityPanelTop",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val phone = workspaceNavigationMode(maxWidth, maxHeight, posture).isBar
        val sides =
            if (phone) {
                PanelSideInsets(
                    left = insets.calculateLeftPadding(direction),
                    right = insets.calculateRightPadding(direction),
                    top = top.coerceIn(0.dp, insets.calculateTopPadding()),
                    bottom = insets.calculateBottomPadding(),
                )
            } else {
                PanelSideInsets()
            }
        CompositionLocalProvider(LocalWorkspaceOverBar provides phone, LocalPanelSideInsets provides sides) {
            AdaptiveWorkspaceLayout(
                Modifier.fillMaxSize().padding(insets),
                focusConstraints = ActivityPanelConstraints.LoneFocus,
                centerLoneFocus = true,
                focus = content,
            )
        }
    }
}

@Composable
private fun ActivitySearchHeader(
    title: String,
    onSearch: () -> Unit,
    related: Boolean,
) {
    val foldable = rememberFoldableLayoutInfo()
    val direction = LocalLayoutDirection.current
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ),
    ) {
        val (origin, trackOrigin) = rememberWindowOrigin()
        BoxWithConstraints(Modifier.fillMaxWidth().then(trackOrigin), contentAlignment = AbsoluteAlignment.TopLeft) {
            val hinge = foldable.hinge
            val beside = hinge?.isSeparating == true && hinge.orientation == FoldableHingeOrientation.Vertical
            val composition =
                resolveWorkspaceComposition(
                    width = maxWidth,
                    height = maxHeight,
                    focus = if (related) ActivityPanelConstraints.relatedFocus(fontScale) else ActivityPanelConstraints.LoneFocus,
                    browse = if (related) ActivityPanelConstraints.relatedBrowse(fontScale) else null,
                    foldable = foldable,
                    origin = origin,
                    browseOnStart = related,
                    layoutDirection = direction,
                    centerLoneFocus = !related,
                )
            val source = composition.browse ?: composition.focus
            // Search lines up with the panel it searches, when a fold or a wide window moves that panel off the edge.
            val placement =
                if (beside || (!related && source.width == ActivityPanelConstraints.LoneFocus.maximumWidth)) {
                    Modifier
                        .absoluteOffset { IntOffset((source.x - Spacing.lg).roundToPx(), 0) }
                        .width(source.width + Spacing.lg * 2)
                } else {
                    Modifier.fillMaxWidth()
                }
            WorkspaceAppBar(title, onSearch, placement)
        }
    }
}
