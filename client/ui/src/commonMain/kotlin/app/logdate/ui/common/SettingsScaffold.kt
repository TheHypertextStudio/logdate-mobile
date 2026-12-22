@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.stringResource

/**
 * Shared scaffold for settings screens.
 *
 * Encapsulates the common boilerplate: collapsing [LargeFlexibleTopAppBar] with a back button,
 * [DefaultSettingsContentContainer] width constraint, navigation-bar insets, and a
 * [LazyColumn] with standard spacing. Screens supply only their title and list items.
 *
 * @param title The screen title shown in the collapsing top bar.
 * @param onBack Callback when the user taps the back arrow.
 * @param modifier Modifier applied to the root scaffold.
 * @param snackbarHostState Optional snackbar host; when non-null, a [SnackbarHost] is shown.
 * @param topBarColors Optional custom colors for the [LargeFlexibleTopAppBar].
 * @param listState Scroll state of the [LazyColumn]; pass one to scroll the list from outside.
 * @param content Items to display inside the [LazyColumn].
 */
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    topBarColors: TopAppBarColors? = null,
    maxContentWidth: Dp = 600.dp,
    actions: @Composable RowScope.() -> Unit = {},
    compactHeader: Boolean = false,
    titleMaxLines: Int = Int.MAX_VALUE,
    listState: LazyListState = rememberLazyListState(),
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
    ) { paddingValues, contentPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().consumeWindowInsets(paddingValues),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            content()
        }
    }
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
    maxContentWidth: Dp = 600.dp,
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
    ) { paddingValues, contentPadding ->
        LazyVerticalGrid(
            columns = columns,
            state = state,
            modifier = Modifier.fillMaxWidth().consumeWindowInsets(paddingValues),
            contentPadding =
                PaddingValues(
                    start = contentPadding.calculateStartPadding(layoutDirection) + Spacing.lg,
                    end = contentPadding.calculateEndPadding(layoutDirection) + Spacing.lg,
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

/**
 * The header, width limit and insets every settings page shares. [body] gets the scaffold's own
 * padding, to consume, and the padding its scrolling content starts from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffoldFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    topBarColors: TopAppBarColors? = null,
    maxContentWidth: Dp = 600.dp,
    actions: @Composable RowScope.() -> Unit = {},
    compactHeader: Boolean = false,
    titleMaxLines: Int = Int.MAX_VALUE,
    bottomBar: @Composable () -> Unit = {},
    body: @Composable (paddingValues: PaddingValues, contentPadding: PaddingValues) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val scrollBehavior =
        if (compactHeader) {
            TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
        } else {
            TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        }
    val navigationIcon: @Composable () -> Unit = {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(Res.string.common_back))
        }
    }

    Scaffold(
        modifier =
            modifier
                .applyScreenStyles()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideInset = if (maxWidth > maxContentWidth) (maxWidth - maxContentWidth) / 2 else 0.dp
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (compactHeader) {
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
        DefaultSettingsContentContainer(maxWidth = maxContentWidth) {
            body(
                paddingValues,
                // Add a margin on top of the scaffold inset so the first item keeps breathing
                // room below the top bar — including when it is fully collapsed and would
                // otherwise sit flush against the content.
                PaddingValues(
                    start = paddingValues.calculateStartPadding(layoutDirection),
                    end = paddingValues.calculateEndPadding(layoutDirection),
                    top = paddingValues.calculateTopPadding() + Spacing.md,
                    bottom = paddingValues.calculateBottomPadding(),
                ),
            )
        }
    }
}
