@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.stringResource

/**
 * Describes whether a settings screen is rendered inside a dual-pane host and whether it is the
 * root page of its category. Category roots inside dual-pane hosts omit their redundant back arrow
 * because the overview pane keeps the single navigation control.
 */
@Immutable
data class SettingsPaneContext(
    val isDualPane: Boolean = false,
    val isCategoryRoot: Boolean = false,
)

/** Host-provided pane placement context for [SettingsScaffold]. */
val LocalSettingsPaneContext = staticCompositionLocalOf { SettingsPaneContext() }

private val TwoColumnMaxWidth = 1200.dp

/**
 * Shared scaffold for settings screens.
 *
 * Encapsulates the collapsing [LargeFlexibleTopAppBar] with context-aware back navigation,
 * automatic compact headers on short viewports, [DefaultSettingsContentContainer] width constraint,
 * navigation-bar insets, and a [LazyColumn] with standard section spacing.
 *
 * When [secondaryContent] is supplied, the body splits into two balanced side-by-side lists inside
 * this single scaffold on wide viewports ([SettingsDefaults.TwoColumnDetailBreakpoint]) or around a
 * vertical foldable hinge while keeping the top bar, back action, snackbar, and insets intact.
 */
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    topBarColors: TopAppBarColors? = null,
    maxContentWidth: Dp = SettingsDefaults.SingleColumnMaxWidth,
    actions: @Composable RowScope.() -> Unit = {},
    compactHeader: Boolean = false,
    titleMaxLines: Int = Int.MAX_VALUE,
    listState: LazyListState = rememberLazyListState(),
    secondaryListState: LazyListState = rememberLazyListState(),
    foldableLayoutInfo: FoldableLayoutInfo = rememberFoldableLayoutInfo(),
    secondaryContent: (LazyListScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    SettingsScaffoldFrame(
        title = title,
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        topBarColors = topBarColors,
        maxContentWidth = maxContentWidth,
        actions = actions,
        compactHeader = compactHeader,
        titleMaxLines = titleMaxLines,
        allowsWideContent = secondaryContent != null,
    ) { paddingValues, contentPadding, containerWidth ->
        val wideTwoColumns = secondaryContent != null && containerWidth >= SettingsDefaults.TwoColumnDetailBreakpoint
        ContentSwap(
            targetState = secondaryContent != null,
            modifier = Modifier.fillMaxSize(),
            label = "settingsScaffoldBodyMode",
        ) { hasSecondary ->
            if (hasSecondary && secondaryContent != null) {
                SettingsDualColumnBody(
                    paddingValues = paddingValues,
                    contentPadding = contentPadding,
                    maxContentWidth = maxContentWidth,
                    wideTwoColumns = wideTwoColumns,
                    foldableLayoutInfo = foldableLayoutInfo,
                    listState = listState,
                    secondaryListState = secondaryListState,
                    primaryContent = content,
                    secondaryContent = secondaryContent,
                )
            } else {
                DefaultSettingsContentContainer(maxWidth = maxContentWidth) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().consumeWindowInsets(paddingValues),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDualColumnBody(
    paddingValues: PaddingValues,
    contentPadding: PaddingValues,
    maxContentWidth: Dp,
    wideTwoColumns: Boolean,
    foldableLayoutInfo: FoldableLayoutInfo,
    listState: LazyListState,
    secondaryListState: LazyListState,
    primaryContent: LazyListScope.() -> Unit,
    secondaryContent: LazyListScope.() -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val verticalTop = contentPadding.calculateTopPadding()
    val verticalBottom = contentPadding.calculateBottomPadding()
    val startInset = contentPadding.calculateStartPadding(layoutDirection)
    val endInset = contentPadding.calculateEndPadding(layoutDirection)
    val startPanePadding =
        PaddingValues(
            start = startInset + SettingsDefaults.ContentHorizontalPadding,
            end = SettingsDefaults.ContentHorizontalPadding / 2,
            top = verticalTop,
            bottom = verticalBottom,
        )
    val endPanePadding =
        PaddingValues(
            start = SettingsDefaults.ContentHorizontalPadding / 2,
            end = endInset + SettingsDefaults.ContentHorizontalPadding,
            top = verticalTop,
            bottom = verticalBottom,
        )

    FoldableBookLayout(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(paddingValues),
        foldableLayoutInfo = foldableLayoutInfo,
        startPane = {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = startPanePadding,
                verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                content = primaryContent,
            )
        },
        endPane = {
            LazyColumn(
                state = secondaryListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = endPanePadding,
                verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                content = secondaryContent,
            )
        },
        standardContent = {
            ContentSwap(
                targetState = wideTwoColumns,
                modifier = Modifier.fillMaxSize(),
                label = "settingsDualColumnLayout",
            ) { useTwoColumns ->
                if (useTwoColumns) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Row(
                            modifier = Modifier.widthIn(max = TwoColumnMaxWidth).fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentPadding =
                                    PaddingValues(
                                        start = startInset + SettingsDefaults.ContentHorizontalPadding,
                                        end = 0.dp,
                                        top = verticalTop,
                                        bottom = verticalBottom,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                                content = primaryContent,
                            )
                            LazyColumn(
                                state = secondaryListState,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentPadding =
                                    PaddingValues(
                                        start = 0.dp,
                                        end = endInset + SettingsDefaults.ContentHorizontalPadding,
                                        top = verticalTop,
                                        bottom = verticalBottom,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                                content = secondaryContent,
                            )
                        }
                    }
                } else {
                    DefaultSettingsContentContainer(maxWidth = maxContentWidth) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = contentPadding,
                            verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                        ) {
                            primaryContent()
                            secondaryContent()
                        }
                    }
                }
            }
        },
    )
}

/**
 * [SettingsScaffold] for a settings page that is a grid of things, such as photos to choose from.
 *
 * It has the same collapsing header, width limit and insets, and lays [content] out in [columns]
 * with [itemSpacing] between cells and the standard side margin. [bottomBar] sits over the bottom
 * of the page, and the grid leaves room for it.
 */
@Composable
fun SettingsGridScaffold(
    title: String,
    onBack: () -> Unit,
    columns: GridCells,
    modifier: Modifier = Modifier,
    maxContentWidth: Dp = SettingsDefaults.SingleColumnMaxWidth,
    itemSpacing: Dp = Spacing.sm,
    state: LazyGridState = rememberLazyGridState(),
    bottomBar: @Composable () -> Unit = {},
    content: LazyGridScope.() -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    SettingsScaffoldFrame(
        title = title,
        onBack = onBack,
        modifier = modifier,
        maxContentWidth = maxContentWidth,
        bottomBar = bottomBar,
    ) { paddingValues, contentPadding, _ ->
        DefaultSettingsContentContainer(maxWidth = maxContentWidth) {
            LazyVerticalGrid(
                columns = columns,
                state = state,
                modifier = Modifier.fillMaxWidth().consumeWindowInsets(paddingValues),
                contentPadding =
                    PaddingValues(
                        start = contentPadding.calculateStartPadding(layoutDirection) + SettingsDefaults.ContentHorizontalPadding,
                        end = contentPadding.calculateEndPadding(layoutDirection) + SettingsDefaults.ContentHorizontalPadding,
                        top = contentPadding.calculateTopPadding(),
                        bottom = contentPadding.calculateBottomPadding() + Spacing.lg,
                    ),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
            ) {
                content()
            }
        }
    }
}

/**
 * The header, width limit and insets every settings page shares. [body] gets the scaffold's own
 * padding to consume, the padding its scrolling content starts from, and the available width.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffoldFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    topBarColors: TopAppBarColors? = null,
    maxContentWidth: Dp = SettingsDefaults.SingleColumnMaxWidth,
    actions: @Composable RowScope.() -> Unit = {},
    compactHeader: Boolean = false,
    titleMaxLines: Int = Int.MAX_VALUE,
    allowsWideContent: Boolean = false,
    bottomBar: @Composable () -> Unit = {},
    body: @Composable (paddingValues: PaddingValues, contentPadding: PaddingValues, containerWidth: Dp) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val paneContext = LocalSettingsPaneContext.current
    val showBackButton = !(paneContext.isDualPane && paneContext.isCategoryRoot)
    val navigationIcon: @Composable () -> Unit =
        if (showBackButton) {
            {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(Res.string.common_back))
                }
            }
        } else {
            {}
        }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerWidth = maxWidth
        val useCompactHeader = compactHeader || maxHeight < SettingsDefaults.CompactHeaderMaxHeight
        val headerMaxWidth =
            if (allowsWideContent && containerWidth >= SettingsDefaults.TwoColumnDetailBreakpoint) {
                TwoColumnMaxWidth
            } else {
                maxContentWidth
            }
        val scrollBehavior =
            if (useCompactHeader) {
                TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
            } else {
                TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
            }
        val sideInset = if (containerWidth > headerMaxWidth) (containerWidth - headerMaxWidth) / 2 else 0.dp

        Scaffold(
            modifier =
                Modifier
                    .fillMaxSize()
                    .applyScreenStyles()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (useCompactHeader) {
                    TopAppBar(
                        title = { AppBarTitle(title) },
                        navigationIcon = navigationIcon,
                        modifier = Modifier.padding(horizontal = sideInset),
                        scrollBehavior = scrollBehavior,
                        actions = actions,
                        colors = topBarColors ?: TopAppBarDefaults.topAppBarColors(),
                    )
                } else {
                    LargeFlexibleTopAppBar(
                        title = {
                            Text(
                                title,
                                maxLines = titleMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.headingText(),
                            )
                        },
                        navigationIcon = navigationIcon,
                        modifier = Modifier.padding(horizontal = sideInset),
                        scrollBehavior = scrollBehavior,
                        actions = actions,
                        colors = topBarColors ?: TopAppBarDefaults.topAppBarColors(),
                    )
                }
            },
            bottomBar = bottomBar,
            snackbarHost = {
                @StaticBranch(StaticBranchReason.OptionalSlot)
                if (snackbarHostState != null) {
                    SnackbarHost(snackbarHostState)
                }
            },
        ) { paddingValues ->
            body(
                paddingValues,
                // Keep a compact breathing cushion below the top bar so the first item stays clear
                // when collapsed without opening an oversized gap when expanded.
                PaddingValues(
                    start = paddingValues.calculateStartPadding(layoutDirection),
                    end = paddingValues.calculateEndPadding(layoutDirection),
                    top = paddingValues.calculateTopPadding() + Spacing.xs,
                    bottom = paddingValues.calculateBottomPadding() + Spacing.lg,
                ),
                containerWidth,
            )
        }
    }
}
