@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.logdate.ui.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalWideNavigationRail
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.logdate.ui.common.headingText
import app.logdate.ui.creation.rememberEntryCreationSource
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import kotlinx.coroutines.launch
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.workspace_create_label
import logdate.client.ui.generated.resources.workspace_journals_label
import logdate.client.ui.generated.resources.workspace_navigation_collapse
import logdate.client.ui.generated.resources.workspace_navigation_expand
import org.jetbrains.compose.resources.stringResource

/** Labels are one or two words and must never wrap, so the bar stops following the system text size here. */
private const val MAX_BAR_FONT_SCALE = 1.3f

private const val NAVIGATION_MOTION_MS = 300

/** Wide rail items start 20dp from the edge; the header lines up with them. */
private val RAIL_ITEM_INSET = 20.dp

/** One motion for every navigation change as a window resizes, so nothing jumps; reduced motion snaps. */
internal fun <T> navigationMotion(reduceMotion: Boolean): FiniteAnimationSpec<T> =
    if (reduceMotion) snap() else tween(NAVIGATION_MOTION_MS, easing = FastOutSlowInEasing)

data class WorkspaceDestination(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val unselectedIcon: ImageVector = icon,
)

/** What one destination adds to the header, such as adding photos to the Library. */
data class WorkspaceDestinationAction(
    val label: String,
    val icon: Painter,
    val onClick: () -> Unit,
)

/** A journal the expanded rail links to; [id] is handed back to [WorkspaceRailJournals.onOpen]. */
data class WorkspaceRailJournal(
    val id: String,
    val title: String,
)

/**
 * The journals an expanded, non-modal rail lists below the destinations: the first [MAX_VISIBLE] of
 * [items]; the Journals destination holds the rest.
 */
data class WorkspaceRailJournals(
    val items: List<WorkspaceRailJournal>,
    val onOpen: (String) -> Unit,
) {
    companion object {
        const val MAX_VISIBLE = 4
    }
}

/**
 * The only Home owner of navigation, system insets, destination header and creation placement.
 *
 * On phones, the app bar and bottom navigation hide while [content] scrolls on and return when it
 * scrolls back, as [WorkspaceChromeScroll] describes. The bottom navigation gives up its height as it
 * leaves, so [content] grows into the room gradually. Rails stay in place.
 *
 * A destination gets this by scrolling with a standard scrolling container, such as `LazyColumn` or
 * `Modifier.verticalScroll`. It adds no bar of its own and no padding for this one.
 *
 * @param destinationAction What the selected destination adds to the header. On phones it takes the
 *   place of the create button, so the header holds one main action. Rails keep theirs beside it.
 * @param dock A small player or similar that stays under the content while someone browses. It hides with
 *   the navigation in full-screen flows, and stays when only scrolling hides the navigation.
 * @param createDrop Lets files and text dropped on the create button start something new.
 */
@Composable
fun WorkspaceScaffold(
    destinations: List<WorkspaceDestination>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    onCreate: (() -> Unit)? = null,
    createLabel: String = stringResource(Res.string.workspace_create_label),
    createEntryTransition: Boolean = true,
    onSearch: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    status: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    bottomEdge: WorkspaceBottomEdge? = null,
    journals: WorkspaceRailJournals? = null,
    createOnPull: Boolean = false,
    destinationAction: WorkspaceDestinationAction? = null,
    createDrop: WorkspaceCreateDrop? = null,
    dock: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val selected = destinations.firstOrNull { it.key == selectedKey } ?: destinations.firstOrNull() ?: return
    val holder = rememberSaveableStateHolder()
    val entryCreateSource = rememberEntryCreationSource()
    val posture = rememberFoldableLayoutInfo().posture
    BoxWithConstraints(modifier.fillMaxSize()) {
        val navigation = workspaceNavigationMode(maxWidth, maxHeight, posture)
        val rail = !navigation.isBar
        val largeText = LocalDensity.current.fontScale >= 1.5f
        val headerCreate = !rail && destinationAction == null
        val canvas = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Canvas)
        val edge = bottomEdge ?: rememberWorkspaceBottomEdge(selected.key)
        // On phones the app bar and navigation bar step aside while the content scrolls into
        // itself and return on any scroll back, at the top, or on a new destination.
        val chromeScroll = rememberWorkspaceChromeScroll(selected.key, allowed = !rail)
        val chromeHidden = chromeScroll.hidden
        val navigationCover = remember { WorkspaceNavigationCover() }
        val reduceMotion = rememberSystemReduceMotion().value
        val barColor by animateColorAsState(
            MaterialTheme.colorScheme.workspaceContainer(if (edge.reached) WorkspaceSurface.Panel else WorkspaceSurface.Canvas),
            animationSpec = navigationMotion(reduceMotion),
            label = "workspaceBarColor",
        )
        // In a desktop window the app bar moves into the window's caption bar, between the system's
        // own controls, unless the text is too large to fit its height.
        val captionBar = if (onSearch != null) LocalWorkspaceCaptionBar.current ?: rememberPlatformCaptionBar(canvas) else null
        val appBarInCaption = captionBar?.takeIf { it.height >= MIN_CAPTION_APP_BAR_HEIGHT && !largeText }
        val fontScale = LocalDensity.current.fontScale
        val backdrop = remember(maxWidth, fontScale) { WorkspaceBackdrop() }
        val appBarEnter = fadeIn(navigationMotion(reduceMotion)) + expandVertically(navigationMotion(reduceMotion))
        val appBarExit = fadeOut(navigationMotion(reduceMotion)) + shrinkVertically(navigationMotion(reduceMotion))
        val headerActions: @Composable RowScope.() -> Unit = {
            @StaticBranch(StaticBranchReason.OptionalSlot)
            onCreate?.let {
                AnimatedVisibility(
                    headerCreate,
                    enter = fadeIn(navigationMotion(reduceMotion)) + expandHorizontally(navigationMotion(reduceMotion)),
                    exit = fadeOut(navigationMotion(reduceMotion)) + shrinkHorizontally(navigationMotion(reduceMotion)),
                ) {
                    WorkspaceCreateAction(
                        it,
                        createLabel,
                        createEntryTransition,
                        entryCreateSource,
                        active = headerCreate,
                        drop = createDrop,
                    )
                }
            }
            Presence(value = destinationAction, axis = PresenceAxis.Horizontal) { action ->
                FilledTonalIconButton(onClick = action.onClick) { Icon(action.icon, action.label) }
            }
            actions()
        }
        val railCreate: (@Composable (Boolean) -> Unit)? =
            onCreate?.let { create ->
                { extended ->
                    WorkspaceCreateAction(
                        create,
                        createLabel,
                        createEntryTransition,
                        entryCreateSource,
                        extended = extended,
                        active = rail,
                        drop = createDrop,
                    )
                }
            }
        val baseInsets =
            if (appBarInCaption != null) WindowInsets.safeDrawing.exclude(WindowInsets.captionBar) else WindowInsets.safeDrawing
        val scaffoldWindowInsets =
            if (rail) baseInsets else baseInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        val systemBottom =
            if (rail) {
                0.dp
            } else {
                WindowInsets.navigationBars
                    .union(WindowInsets.displayCutout)
                    .asPaddingValues()
                    .calculateBottomPadding()
            }
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        Scaffold(
            snackbarHost = {
                val snackbarBottom =
                    if (!rail && (chromeHidden || navigationCover.active)) (systemBottom - imeBottom).coerceAtLeast(0.dp) else 0.dp
                Box(Modifier.padding(bottom = snackbarBottom)) { snackbarHost() }
            },
            containerColor = canvas,
            contentWindowInsets = scaffoldWindowInsets,
            bottomBar = {
                AnimatedVisibility(
                    !rail && !chromeHidden && !navigationCover.active,
                    // The bar gives up its height as it slides, so the content grows into the room it leaves.
                    enter =
                        fadeIn(navigationMotion(reduceMotion)) +
                            expandVertically(navigationMotion(reduceMotion), expandFrom = Alignment.Top),
                    exit =
                        fadeOut(navigationMotion(reduceMotion)) +
                            shrinkVertically(navigationMotion(reduceMotion), shrinkTowards = Alignment.Top),
                ) {
                    val horizontal = navigation == WorkspaceNavigationMode.ShortBarHorizontal
                    val iconPosition = if (horizontal) NavigationItemIconPosition.Start else NavigationItemIconPosition.Top
                    val arrangement =
                        if (horizontal) ShortNavigationBarArrangement.Centered else ShortNavigationBarDefaults.arrangement
                    val density = LocalDensity.current
                    val barDensity = Density(density.density, minOf(density.fontScale, MAX_BAR_FONT_SCALE))
                    CompositionLocalProvider(LocalDensity provides barDensity) {
                        ShortNavigationBar(
                            containerColor = barColor,
                            arrangement = arrangement,
                            modifier = Modifier.animateContentSize(navigationMotion(reduceMotion)),
                        ) {
                            destinations.forEach { destination ->
                                val isSelected = selected.key == destination.key
                                ShortNavigationBarItem(
                                    selected = isSelected,
                                    onClick = { onSelect(destination.key) },
                                    iconPosition = iconPosition,
                                    icon = { Icon(if (isSelected) destination.icon else destination.unselectedIcon, null) },
                                    label = { Text(destination.title) },
                                )
                            }
                        }
                    }
                }
            },
        ) { scaffoldInsets ->
            val bottomInset =
                if (rail) {
                    0.dp
                } else {
                    workspaceUncoveredBottomInset(
                        systemBottom = systemBottom,
                        barBottom = scaffoldInsets.calculateBottomPadding(),
                        imeBottom = imeBottom,
                    )
                }
            var dockHeight by remember { mutableStateOf(0.dp) }
            val direction = LocalLayoutDirection.current
            val panelSides =
                if (rail) {
                    PanelSideInsets()
                } else {
                    PanelSideInsets(scaffoldInsets.calculateLeftPadding(direction), scaffoldInsets.calculateRightPadding(direction))
                }
            SideEffect { backdrop.systemTop = scaffoldInsets.calculateTopPadding() }
            CompositionLocalProvider(
                LocalWorkspaceBackdrop provides backdrop.takeIf { navigation.isBar && appBarInCaption == null },
            ) {
                WorkspaceSearchHost {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(scaffoldInsets)
                            .consumeWindowInsets(scaffoldInsets)
                            .imePadding(),
                    ) {
                        @StaticBranch(StaticBranchReason.LayoutStructure)
                        if (appBarInCaption != null && onSearch != null) {
                            WorkspaceCaptionAppBar(selected.title, appBarInCaption, onSearch, headerActions)
                        }
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            AnimatedVisibility(
                                rail,
                                enter = fadeIn(navigationMotion(reduceMotion)) + expandHorizontally(navigationMotion(reduceMotion)),
                                exit = fadeOut(navigationMotion(reduceMotion)) + shrinkHorizontally(navigationMotion(reduceMotion)),
                            ) {
                                WorkspaceNavigationRail(
                                    destinations = destinations,
                                    selectedKey = selected.key,
                                    onSelect = onSelect,
                                    defaultExpanded = navigation == WorkspaceNavigationMode.Sidebar,
                                    modal = navigation == WorkspaceNavigationMode.Rail,
                                    containerColor = canvas,
                                    createAction = railCreate,
                                    journals = journals,
                                )
                            }
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                // The bar stays above a map that fills the screen behind it, and is measured before the content.
                                Column(Modifier.zIndex(1f).onSizeChanged { backdrop.onAppBarMeasured(it.height) }) {
                                    @StaticBranch(StaticBranchReason.LayoutStructure)
                                    if (appBarInCaption == null) {
                                        AnimatedVisibility(
                                            !chromeHidden,
                                            enter = appBarEnter,
                                            exit = appBarExit,
                                        ) {
                                            @StaticBranch(StaticBranchReason.OptionalSlot)
                                            if (onSearch != null) {
                                                WorkspaceAppBar(selected.title, onSearch, actions = headerActions)
                                            } else {
                                                PanelHeader(selected.title, role = PanelHeaderRole.Destination, actions = headerActions)
                                            }
                                        }
                                    }
                                    status()
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .nestedScroll(edge.connection)
                                        .nestedScroll(chromeScroll.connection),
                                ) {
                                    val viewport: @Composable () -> Unit = {
                                        CompositionLocalProvider(
                                            LocalWorkspaceHosted provides true,
                                            LocalWorkspaceOverBar provides navigation.isBar,
                                            LocalPanelSideInsets provides panelSides,
                                            LocalWorkspaceNavigationCover provides navigationCover,
                                            LocalWorkspaceBottomInset provides (bottomInset - dockHeight).coerceAtLeast(0.dp),
                                            LocalWorkspaceChromeHidden provides (!rail && chromeHidden),
                                        ) {
                                            holder.SaveableStateProvider(selected.key) { content() }
                                        }
                                    }
                                    // The pull stays mounted and only enables where it creates, so switching destinations
                                    // never re-parents the destination's content.
                                    WorkspaceEntryPull(
                                        onCreate = onCreate ?: {},
                                        enabled = createOnPull && createEntryTransition && onCreate != null,
                                        content = viewport,
                                    )
                                }
                                WorkspaceDock(
                                    visible = !navigationCover.active,
                                    beside = rail,
                                    color = if (rail) canvas else barColor,
                                    bottomInset = bottomInset,
                                    onHeight = { dockHeight = it },
                                    dock = dock,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What stays under the content while someone browses, above the navigation bar or the system's own bar.
 * With nothing in [dock] it has no height, so the content keeps the whole screen. [beside] a rail it lines up
 * with the first panel. Over a navigation bar it is centered, like the bar's own items.
 */
@Composable
private fun WorkspaceDock(
    visible: Boolean,
    beside: Boolean,
    color: Color,
    bottomInset: Dp,
    onHeight: (Dp) -> Unit,
    dock: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxWidth()
            .background(color)
            .onSizeChanged { onHeight(with(density) { it.height.toDp() }) },
        contentAlignment = Alignment.TopCenter,
    ) {
        Presence(visible = visible) {
            // The dock brings its own height, and only then does it keep clear of the system bar.
            Layout(content = dock) { measurables, constraints ->
                val edge = Spacing.lg.roundToPx()
                val room = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - edge * 2).coerceAtLeast(0))
                val shown = measurables.map { it.measure(room) }
                val height = shown.maxOfOrNull { it.height } ?: 0
                val clearance = bottomInset.roundToPx().coerceAtMost(height)
                layout(constraints.maxWidth, height + clearance) {
                    shown.forEach { it.placeRelative(if (beside) edge else (constraints.maxWidth - it.width) / 2, 0) }
                }
            }
        }
    }
}

/** Uncovered bottom system inset when the navigation bar and IME are not occupying it. */
internal fun workspaceUncoveredBottomInset(
    systemBottom: Dp,
    barBottom: Dp,
    imeBottom: Dp,
): Dp = (systemBottom - maxOf(barBottom, imeBottom)).coerceAtLeast(0.dp)

/** A caption bar shorter than this cannot hold the search field and account button. */
private val MIN_CAPTION_APP_BAR_HEIGHT = 40.dp

/**
 * The wide rail with the menu button Material puts in its header. It starts expanded on wide windows and
 * collapsed otherwise; the button expands or collapses it, and on medium windows the expanded rail
 * overlays the content instead of pushing it aside.
 */
@Composable
private fun WorkspaceNavigationRail(
    destinations: List<WorkspaceDestination>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    defaultExpanded: Boolean,
    modal: Boolean,
    containerColor: Color,
    createAction: (@Composable (extended: Boolean) -> Unit)?,
    journals: WorkspaceRailJournals?,
) {
    val state =
        rememberWideNavigationRailState(if (defaultExpanded) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(defaultExpanded) {
        if (defaultExpanded) state.expand() else state.collapse()
    }
    val railExpanded = state.targetValue == WideNavigationRailValue.Expanded
    val toggleLabel =
        stringResource(if (railExpanded) Res.string.workspace_navigation_collapse else Res.string.workspace_navigation_expand)
    val header: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = RAIL_ITEM_INSET), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            IconButton(onClick = { scope.launch { state.toggle() } }) {
                Icon(if (railExpanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu, toggleLabel)
            }
            createAction?.invoke(railExpanded)
        }
    }
    val items: @Composable () -> Unit = {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = if (railExpanded) Arrangement.Top else Arrangement.spacedBy(4.dp),
        ) {
            destinations.forEach { destination ->
                val isSelected = selectedKey == destination.key
                WideNavigationRailItem(
                    railExpanded = railExpanded,
                    selected = isSelected,
                    onClick = {
                        onSelect(destination.key)
                        if (modal) scope.launch { state.collapse() }
                    },
                    icon = { Icon(if (isSelected) destination.icon else destination.unselectedIcon, null) },
                    label = { Text(destination.title) },
                )
            }
            Presence(value = journals?.takeIf { railExpanded && !modal && it.items.isNotEmpty() }) { shown ->
                Column { RailJournals(shown) }
            }
        }
    }
    val railContentPadding = PaddingValues(top = Spacing.sm, bottom = Spacing.md)
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (modal) {
        ModalWideNavigationRail(
            state = state,
            colors = WideNavigationRailDefaults.colors(containerColor = containerColor),
            windowInsets = WindowInsets(0, 0, 0, 0),
            contentPadding = railContentPadding,
            header = header,
            modifier = Modifier.fillMaxHeight(),
            content = items,
        )
    } else {
        WideNavigationRail(
            state = state,
            colors = WideNavigationRailDefaults.colors(containerColor = containerColor),
            windowInsets = WindowInsets(0, 0, 0, 0),
            contentPadding = railContentPadding,
            header = header,
            modifier = Modifier.fillMaxHeight(),
            content = items,
        )
    }
}

@Composable
private fun RailJournals(journals: WorkspaceRailJournals) {
    if (journals.items.isEmpty()) return
    Text(
        stringResource(Res.string.workspace_journals_label),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.headingText().padding(start = RAIL_ITEM_INSET + 16.dp, top = Spacing.md, bottom = Spacing.xs),
    )
    journals.items.take(WorkspaceRailJournals.MAX_VISIBLE).forEach { journal ->
        WideNavigationRailItem(
            railExpanded = true,
            selected = false,
            onClick = { journals.onOpen(journal.id) },
            icon = { Icon(PlatformIcons.journal(), null) },
            label = { Text(journal.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }
}
