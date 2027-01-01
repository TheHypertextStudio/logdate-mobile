@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.app_name
import org.jetbrains.compose.resources.stringResource

/**
 * Frames direct links and nested details; a composed Home panel already has a host.
 *
 * With [composePanels] off, [content] places its own panels, as a map with its list does. On a phone it then gets what
 * [WorkspaceScaffold] gives it: a map fills the screen behind the app bar and the status bar, and the controls on the
 * map stay clear of both.
 */
@Composable
fun WorkspaceRouteFrame(
    composePanels: Boolean = true,
    focusConstraints: PanelConstraints = PanelConstraints.Reading,
    content: @Composable () -> Unit,
) {
    if (LocalWorkspaceHosted.current) {
        content()
        return
    }
    val posture = rememberFoldableLayoutInfo().posture
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val overScreen = !composePanels && workspaceNavigationMode(maxWidth, maxHeight, posture).isBar
        val fontScale = LocalDensity.current.fontScale
        val backdrop = remember(maxWidth, fontScale) { WorkspaceBackdrop() }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Canvas),
            contentWindowInsets =
                if (overScreen) {
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                } else {
                    WindowInsets.safeDrawing
                },
        ) { insets ->
            // Read while composing, so a status bar that arrives or leaves later is recorded too.
            val systemTop = insets.calculateTopPadding()
            SideEffect { backdrop.systemTop = systemTop }
            CompositionLocalProvider(
                LocalWorkspaceHosted provides true,
                LocalWorkspaceBackdrop provides backdrop.takeIf { overScreen },
            ) {
                WorkspaceSearchHost {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(insets)
                            .consumeWindowInsets(insets)
                            .imePadding(),
                    ) {
                        // The bar stays above a map that fills the screen behind it, and is measured before the content.
                        Box(Modifier.zIndex(1f).onSizeChanged { backdrop.onAppBarMeasured(it.height) }) {
                            RouteAppBar(focusConstraints.maximumWidth)
                        }
                        @StaticBranch(StaticBranchReason.LayoutStructure)
                        if (composePanels) {
                            AdaptiveWorkspaceLayout(Modifier.weight(1f), focusConstraints = focusConstraints, focus = content)
                        } else {
                            Box(Modifier.weight(1f)) { ScreenEdges(overScreen, insets, content) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteAppBar(maximumWidth: Dp?) {
    @StaticBranch(StaticBranchReason.OptionalSlot)
    LocalWorkspaceSearchAction.current?.let { onSearch ->
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (maximumWidth != null) {
            BoxWithConstraints {
                WorkspaceAppBar(
                    stringResource(Res.string.app_name),
                    onSearch,
                    Modifier
                        .padding(start = if (maxWidth >= 600.dp) Spacing.lg else 0.dp)
                        .widthIn(max = maximumWidth),
                )
            }
        } else {
            WorkspaceAppBar(stringResource(Res.string.app_name), onSearch)
        }
    }
}

/** Tells [content] which edges of a phone's screen it reaches, and what the system keeps of them. */
@Composable
private fun ScreenEdges(
    overScreen: Boolean,
    insets: PaddingValues,
    content: @Composable () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val systemBottom =
        WindowInsets.navigationBars
            .union(WindowInsets.displayCutout)
            .asPaddingValues()
            .calculateBottomPadding()
    val bottom =
        workspaceUncoveredBottomInset(
            systemBottom = systemBottom,
            barBottom = 0.dp,
            imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
        )
    val sides = PanelSideInsets(insets.calculateLeftPadding(direction), insets.calculateRightPadding(direction))
    CompositionLocalProvider(
        LocalWorkspaceOverBar provides overScreen,
        LocalPanelSideInsets provides if (overScreen) sides else PanelSideInsets(),
        LocalWorkspaceBottomInset provides if (overScreen) bottom else 0.dp,
        content = content,
    )
}
