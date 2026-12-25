@file:Suppress("ktlint:standard:function-naming", "ktlint:standard:no-wildcard-imports")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.rewind.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.components.REWIND_COVER_TAG
import app.logdate.feature.rewind.ui.components.RewindCoverCard
import app.logdate.feature.rewind.ui.components.RewindSmallCover
import app.logdate.feature.rewind.ui.components.RewindWeekScene
import app.logdate.feature.rewind.ui.components.keepDatesWhole
import app.logdate.feature.rewind.ui.components.rewindDateLabel
import app.logdate.feature.rewind.ui.detail.rewindAccentColor
import app.logdate.feature.rewind.ui.overview.RewindHistoryUiState
import app.logdate.feature.rewind.ui.overview.RewindOverviewPeriod
import app.logdate.feature.rewind.ui.overview.RewindOverviewScreenUiState
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.buttonRole
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.common.headingText
import app.logdate.ui.content.ImageScrimOverlay
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import app.logdate.ui.workspace.PanelContainment
import app.logdate.ui.workspace.WorkspacePanel
import app.logdate.util.getLocaleFirstDayOfWeek
import coil3.compose.AsyncImage
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.rewind.generated.resources.*
import logdate.client.feature.rewind.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Scrollable weekly entry cards. Opening playback remains an explicit action on a saved story. */
@OptIn(ExperimentalUuidApi::class)
@Composable
fun RewindScreenContent(
    state: RewindOverviewScreenUiState,
    onOpenRewind: RewindOpenCallback,
    onRetryRewind: (() -> Unit)? = null,
    onGenerateAnnualRewind: ((year: Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    selectedPeriod: RewindOverviewPeriod = RewindOverviewPeriod.PreviousWeek,
    onSelectPeriod: ((RewindOverviewPeriod) -> Unit)? = null,
    onRefreshCurrentWeek: (() -> Unit)? = null,
    firstDayOfWeek: DayOfWeek = getLocaleFirstDayOfWeek(),
    onCreateMemory: (() -> Unit)? = null,
    aboveWeeks: (@Composable () -> Unit)? = null,
) {
    // Combine current and past rewinds into a single list, always showing at least current week placeholder
    val generationFailedMessage = stringResource(Res.string.rewind_generation_failed)
    val generatingMessage = stringResource(Res.string.rewind_current_week_generating)
    val isThisWeek = selectedPeriod == RewindOverviewPeriod.ThisWeek
    val emptyWeekMessage = stringResource(if (isThisWeek) Res.string.rewind_this_week_empty else Res.string.rewind_current_week_empty)
    val currentWeekLabel = stringResource(if (isThisWeek) Res.string.rewind_this_week_so_far else Res.string.rewind_last_week)
    val currentWeekTitle = stringResource(if (isThisWeek) Res.string.rewind_current_week_title else Res.string.rewind_last_week_title)
    val loadingMessage = stringResource(Res.string.rewind_loading_message)
    val loadingTitle = stringResource(Res.string.rewind_loading_title)
    val emptyPeriod = state is RewindOverviewScreenUiState.NotReady && !state.isGeneratingRewind && !state.generationFailed
    val preparationAction =
        when {
            emptyPeriod && !isThisWeek && onSelectPeriod != null -> ({ onSelectPeriod(RewindOverviewPeriod.ThisWeek) })
            emptyPeriod && isThisWeek && onCreateMemory != null -> onCreateMemory
            else -> onRetryRewind
        }
    val preparationLabel =
        stringResource(
            when {
                emptyPeriod && !isThisWeek && onSelectPeriod != null -> Res.string.rewind_this_week_so_far
                emptyPeriod && isThisWeek && onCreateMemory != null -> Res.string.rewind_add_memory
                state is RewindOverviewScreenUiState.NotReady && state.generationFailed -> Res.string.rewind_retry_generation
                else -> Res.string.rewind_create_selected_week
            },
        )
    val today =
        if (LocalInspectionMode.current) {
            LocalToday.current
        } else {
            Clock.System
                .now()
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .date
        }
    val rewindItems =
        remember(
            state,
            generationFailedMessage,
            generatingMessage,
            emptyWeekMessage,
            currentWeekLabel,
            currentWeekTitle,
            loadingMessage,
            loadingTitle,
            selectedPeriod,
            firstDayOfWeek,
            today,
        ) {
            when (state) {
                is RewindOverviewScreenUiState.Ready -> {
                    listOf(
                        state.mostRecentRewind.copy(
                            label = currentWeekLabel,
                        ),
                    ) + state.pastRewinds.map { it.toPreview() }
                }

                is RewindOverviewScreenUiState.NotReady -> {
                    val (weekStart, weekEnd) = selectedWeekBounds(selectedPeriod, firstDayOfWeek, today)
                    val currentWeekPlaceholder =
                        RewindPreviewUiState(
                            message =
                                if (state.isGeneratingRewind) {
                                    generatingMessage
                                } else if (state.generationFailed) {
                                    generationFailedMessage
                                } else {
                                    emptyWeekMessage
                                },
                            rewindId = Uuid.random(),
                            label = currentWeekLabel,
                            title = currentWeekTitle,
                            start = weekStart,
                            end = weekEnd,
                            rewindAvailable = false,
                        )

                    listOf(currentWeekPlaceholder) + state.pastRewinds.map { it.toPreview() }
                }

                RewindOverviewScreenUiState.Loading -> {
                    val (weekStart, weekEnd) = selectedWeekBounds(selectedPeriod, firstDayOfWeek, today)
                    listOf(
                        RewindPreviewUiState(
                            message = loadingMessage,
                            rewindId = Uuid.random(),
                            label = currentWeekLabel,
                            title = loadingTitle,
                            start = weekStart,
                            end = weekEnd,
                            rewindAvailable = false,
                        ),
                    )
                }
            }
        }

    // Check if a completed calendar year has enough weekly rewinds to offer a Year in Review.
    val pastRewinds =
        when (state) {
            is RewindOverviewScreenUiState.Ready -> state.pastRewinds
            is RewindOverviewScreenUiState.NotReady -> state.pastRewinds
            RewindOverviewScreenUiState.Loading -> emptyList()
        }
    val annualRewindYear =
        remember(pastRewinds) {
            if (pastRewinds.size < 4) return@remember null
            val currentYear =
                Clock.System
                    .now()
                    .toLocalDateTime(TimeZone.currentSystemDefault())
                    .year
            // Offer the previous completed year if we have rewinds in it and no annual
            // rewind already exists (annual rewinds have a label like "2025").
            val previousYear = currentYear - 1
            val hasWeeklyInPreviousYear = pastRewinds.any { it.startDate.year == previousYear }
            val annualAlreadyExists = pastRewinds.any { it.label == "$previousYear" }
            if (hasWeeklyInPreviousYear && !annualAlreadyExists) previousYear else null
        }

    val covers = remember(rewindItems) { uniqueRewindPreviews(rewindItems).sortedByDescending { it.start } }
    val selectedCover = rewindItems.firstOrNull()
    val selectedIndex = covers.indexOfFirst { it.rewindId == selectedCover?.rewindId }.coerceAtLeast(0)
    var focusedWeek by remember { mutableStateOf<RewindPreviewUiState?>(null) }
    var showsGrid by rememberSaveable { mutableStateOf(false) }
    var jumpRevision by rememberSaveable { mutableIntStateOf(0) }
    // Held above the grid and covers so each keeps its place while the other shows.
    val coverListState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val gridState = rememberLazyGridState()
    var handledAnchor by rememberSaveable { mutableStateOf<String?>(null) }
    var handledJump by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(selectedCover?.rewindId, jumpRevision) {
        val anchor = selectedCover?.rewindId?.toString()
        if (anchor != null && (anchor != handledAnchor || jumpRevision != handledJump)) {
            coverListState.requestScrollToItem(selectedIndex)
            handledAnchor = anchor
            handledJump = jumpRevision
        }
    }
    val gridWeeks =
        remember(covers, selectedCover, selectedPeriod, firstDayOfWeek, today) {
            val (startOfThisWeek, _) = selectedWeekBounds(RewindOverviewPeriod.ThisWeek, firstDayOfWeek, today)
            rewindGridWeeks(covers, selectedCover, selectedPeriod, startOfThisWeek)
        }
    val openGrid = {
        // The week being looked at has to be on screen in the grid for its cover to move there.
        val index = focusedWeek?.let { gridWeeks.indexOf(it.rewindId, canChoosePeriod = onSelectPeriod != null) }
        if (index != null && !gridState.showsWholeItem(index)) {
            gridState.requestScrollToItem(index, -coverListState.layoutInfo.viewportSize.height / 3)
        }
        showsGrid = true
    }
    val pullToGrid = rememberBrowsingPull(direction = 1f, onSwitch = openGrid)
    val pullToCovers = rememberBrowsingPull(direction = -1f) { showsGrid = false }
    LaunchedEffect(showsGrid) { (if (showsGrid) pullToCovers else pullToGrid).reset() }
    PlatformBackHandler(enabled = showsGrid) { showsGrid = false }

    WorkspacePanel(modifier, containment = PanelContainment.Collection) {
        Column(Modifier.fillMaxSize()) {
            RewindControls(
                state,
                selectedPeriod,
                showsGrid = showsGrid,
                onShowGrid = { if (it) openGrid() else showsGrid = false },
                onRefreshCurrentWeek = onRefreshCurrentWeek,
                focusedRewindId = focusedWeek?.rewindId,
            )
            aboveWeeks?.invoke()
            val reduceMotion by rememberSystemReduceMotion()
            // The covers shrink toward the grid as they are pulled, and the grid grows toward the covers.
            val coversScale = { if (reduceMotion) 1f else 1f - PULLED_COVER_SHRINK * pullToGrid.progress }
            val gridScale = { if (reduceMotion) 1f else 1f + PULLED_GRID_GROWTH * pullToCovers.progress }
            RewindBrowseSwap(
                showsGrid = showsGrid,
                coversScale = coversScale,
                gridScale = gridScale,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                covers = {
                    RewindCovers(
                        rewinds = covers,
                        listState = coverListState,
                        onFocusedRewind = { focusedWeek = it },
                        onOpenRewind = onOpenRewind,
                        annualRewindYear = annualRewindYear,
                        onGenerateAnnualRewind = onGenerateAnnualRewind,
                        browseKey = { rewindBrowseKey(it, selectedPeriod.takeIf { _ -> it.rewindId == selectedCover?.rewindId }) },
                        modifier =
                            Modifier
                                .nestedScroll(pullToGrid)
                                .graphicsLayer {
                                    scaleX = coversScale()
                                    scaleY = coversScale()
                                },
                    )
                },
                grid = {
                    RewindGrid(
                        weeks = gridWeeks,
                        onChooseWeek = { week ->
                            coverListState.requestScrollToItem(covers.indexOfFirst { it.rewindId == week.rewindId }.coerceAtLeast(0))
                            showsGrid = false
                        },
                        onChoosePeriod = { period ->
                            jumpRevision++
                            onSelectPeriod?.invoke(period)
                            showsGrid = false
                        },
                        canChoosePeriod = onSelectPeriod != null,
                        state = gridState,
                        modifier =
                            Modifier.nestedScroll(pullToCovers).graphicsLayer {
                                scaleX = gridScale()
                                scaleY = gridScale()
                            },
                    )
                },
            )
            val offersPreparation = state is RewindOverviewScreenUiState.NotReady && !state.isGeneratingRewind && !showsGrid
            Presence(value = preparationAction?.takeIf { offersPreparation }) { action ->
                Button(onClick = action, modifier = Modifier.padding(Spacing.lg)) { Text(preparationLabel) }
            }
        }
    }
}

/** How much smaller the covers are when a pull is about to open the grid. */
private const val PULLED_COVER_SHRINK = 0.16f

/** How much larger the grid is when a pull is about to return to the covers. */
private const val PULLED_GRID_GROWTH = 0.08f

private fun LazyGridState.showsWholeItem(index: Int): Boolean {
    val layout = layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return item.offset.y >= layout.viewportStartOffset && item.offset.y + item.size.height <= layout.viewportEndOffset
}

@Composable
private fun rememberBrowsingPull(
    direction: Float,
    onSwitch: () -> Unit,
): RewindBrowsingPull {
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val reduceMotion = rememberSystemReduceMotion()
    val currentSwitch by rememberUpdatedState(onSwitch)
    return remember(threshold, direction, reduceMotion) {
        RewindBrowsingPull(threshold, direction, { reduceMotion.value }, { currentSwitch() })
    }
}

@Composable
private fun RewindControls(
    state: RewindOverviewScreenUiState,
    selectedPeriod: RewindOverviewPeriod,
    showsGrid: Boolean,
    onShowGrid: (Boolean) -> Unit,
    onRefreshCurrentWeek: (() -> Unit)?,
    focusedRewindId: Uuid? = null,
) {
    var showOptions by remember(selectedPeriod) { mutableStateOf(false) }
    val currentWeek =
        (state as? RewindOverviewScreenUiState.Ready)
            ?.takeIf {
                !showsGrid &&
                    selectedPeriod == RewindOverviewPeriod.ThisWeek &&
                    onRefreshCurrentWeek != null &&
                    (focusedRewindId == null || focusedRewindId == it.mostRecentRewind.rewindId)
            }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.md)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onShowGrid(!showsGrid) }) {
                ContentSwap(showsGrid) { grid ->
                    Icon(
                        imageVector = if (grid) Icons.Default.ViewCarousel else Icons.Default.GridView,
                        contentDescription = stringResource(if (grid) Res.string.rewind_show_covers else Res.string.rewind_show_grid),
                    )
                }
            }
            Presence(value = currentWeek, axis = PresenceAxis.Horizontal) { week ->
                Box {
                    IconButton(onClick = { showOptions = true }) {
                        Icon(PlatformIcons.more(), stringResource(Res.string.rewind_options))
                    }
                    DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.rewind_update)) },
                            enabled = !week.isRefreshing,
                            onClick = {
                                showOptions = false
                                onRefreshCurrentWeek?.invoke()
                            },
                        )
                    }
                }
            }
        }
        Presence(visible = currentWeek?.isRefreshing == true) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(24.dp))
                Text(stringResource(Res.string.rewind_updating), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Presence(visible = currentWeek?.refreshFailed == true) {
            Column {
                Text(
                    stringResource(Res.string.rewind_update_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { onRefreshCurrentWeek?.invoke() }) {
                    Text(stringResource(Res.string.rewind_retry_generation))
                }
            }
        }
    }
}

/**
 * Weeks as large covers. A pane taller than it is wide stacks them; a wider one sets them side by side, so extra
 * width shows more weeks instead of stretching one.
 */
@Composable
private fun RewindCovers(
    rewinds: List<RewindPreviewUiState>,
    listState: LazyListState,
    onOpenRewind: RewindOpenCallback,
    modifier: Modifier = Modifier,
    browseKey: (RewindPreviewUiState) -> String? = { null },
    annualRewindYear: Int? = null,
    onGenerateAnnualRewind: ((year: Int) -> Unit)? = null,
    onFocusedRewind: ((RewindPreviewUiState) -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val bottomInset = LocalWorkspaceBottomInset.current
        val sideBySide = maxWidth > maxHeight
        val pane = DpSize(maxWidth, if (sideBySide) maxHeight - bottomInset else maxHeight)
        val slotHeight = if (sideBySide) pane.height - Spacing.md * 2 else (pane.height * .88f).coerceAtMost(840.dp) - Spacing.md * 2
        val coverSize = rewindCoverSize(DpSize(pane.width - Spacing.lg * 2, slotHeight.coerceIn(1.dp, 840.dp)))
        val pendingSize = pendingRewindCoverSize(pane)

        val focusedIndex by remember(listState, sideBySide) {
            derivedStateOf {
                val layout = listState.layoutInfo
                // A stack settles with a cover in the middle; side by side, with one at the leading edge.
                val focus = if (sideBySide) 0f else (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                layout.visibleItemsInfo.minByOrNull { abs(it.offset + (if (sideBySide) 0f else it.size / 2f) - focus) }?.index
            }
        }
        val focusedRewind = focusedIndex?.let(rewinds::getOrNull)
        LaunchedEffect(focusedRewind) { focusedRewind?.let { onFocusedRewind?.invoke(it) } }

        val covers: LazyListScope.() -> Unit = {
            itemsIndexed(rewinds, key = { _, rewind -> rewind.rewindId }) { index, rewind ->
                FloatingRewindCard(
                    rewind = rewind,
                    onOpenRewind = onOpenRewind,
                    listState = listState,
                    index = index,
                    coverSize = coverSize,
                    pendingSize = pendingSize,
                    modifier = Modifier.rewindBrowseBounds(browseKey(rewind)),
                )
            }
            // Year in Review trigger — shown when a completed year has enough data
            if (annualRewindYear != null && onGenerateAnnualRewind != null) {
                item { AnnualRewindCard(annualRewindYear, onGenerateAnnualRewind) }
            }
        }

        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (sideBySide) {
            LazyRow(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = bottomInset),
                // A few weeks sit in the middle; more than fit start at the leading edge.
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize(),
                content = covers,
            )
        } else {
            LazyColumn(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState),
                contentPadding = PaddingValues(top = Spacing.md, bottom = Spacing.md + bottomInset),
                verticalArrangement = Arrangement.spacedBy(Spacing.md * 2),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
                content = covers,
            )
        }
    }
}

@Composable
private fun AnnualRewindCard(
    year: Int,
    onGenerate: (year: Int) -> Unit,
) {
    Card(
        onClick = { onGenerate(year) },
        modifier =
            Modifier
                .padding(horizontal = Spacing.sm)
                .widthIn(max = 360.dp)
                .heightIn(min = 120.dp)
                .buttonRole(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ),
    ) {
        Box(Modifier.heightIn(min = 120.dp).padding(Spacing.lg), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.annual_rewind_generate, year),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * One week in the list of covers. A saved story opens when tapped; a week without one only says so.
 *
 * [coverSize] is the space for a saved story and [pendingSize] the space for a week without one. When covers are
 * small, both draw the grid's small cover with the week's title.
 */
@Composable
private fun FloatingRewindCard(
    rewind: RewindPreviewUiState,
    onOpenRewind: RewindOpenCallback,
    listState: LazyListState,
    index: Int,
    coverSize: DpSize,
    pendingSize: DpSize,
    modifier: Modifier = Modifier,
) {
    val style =
        when {
            coverSize.isSmallRewindCover() -> CoverStyle.Small
            rewind.rewindAvailable -> CoverStyle.Story
            else -> CoverStyle.Pending
        }
    ContentSwap(targetState = rewind to style, modifier = modifier, contentKey = { it.second }) { (shown, shownStyle) ->
        when (shownStyle) {
            CoverStyle.Small -> {
                RewindSmallCover(
                    rewind = shown,
                    label = rewindDateLabel(shown).keepDatesWhole(),
                    title = shown.title,
                    onClick = { onOpenRewind(RewindOpenRequest(shown.rewindId, shown.period)) }.takeIf { shown.rewindAvailable },
                    onClickLabel = stringResource(Res.string.rewind_open),
                    modifier = Modifier.size(coverSize).rewindSceneBounds(shown.rewindId, RewindSceneEnd.Cover),
                )
            }

            CoverStyle.Story -> {
                RewindWeekScene(shown, onOpenRewind, Modifier.size(coverSize))
            }

            CoverStyle.Pending -> {
                val reduceMotion by rememberSystemReduceMotion()
                val elevation by remember(listState, index, reduceMotion) {
                    derivedStateOf {
                        val layout = listState.layoutInfo
                        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                        val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                        val viewportHalfHeight = (layout.viewportEndOffset - layout.viewportStartOffset) / 2f
                        val distance =
                            item?.let { (it.offset + it.size / 2f - viewportCenter) / viewportHalfHeight.coerceAtLeast(1f) } ?: 1f
                        rewindCoverElevation(distance, reduceMotion)
                    }
                }
                RewindCoverContent(
                    shown,
                    onOpenRewind,
                    pendingSize.height,
                    elevation,
                    Modifier.width(pendingSize.width).testTag(REWIND_COVER_TAG),
                )
            }
        }
    }
}

private enum class CoverStyle { Small, Story, Pending }

@Composable
private fun RewindCoverContent(
    rewind: RewindPreviewUiState,
    onOpenRewind: RewindOpenCallback,
    cardHeight: androidx.compose.ui.unit.Dp,
    elevation: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
) {
    val isMilestone = rewind.milestone != null
    val shape = MaterialTheme.shapes.extraLarge

    Card(
        onClick = {
            if (rewind.rewindAvailable) {
                onOpenRewind(RewindOpenRequest(rewind.rewindId, rewind.period))
            }
        },
        modifier =
            modifier
                .heightIn(min = cardHeight)
                .then(
                    // Milestone weeks get a visibly different frame — the "special pull"
                    // of the set, not just a small badge bolted onto an ordinary card.
                    if (isMilestone) {
                        Modifier.border(
                            width = 2.dp,
                            brush = Brush.linearGradient(MilestoneBorderColors),
                            shape = shape,
                        )
                    } else {
                        Modifier
                    },
                ).buttonRole(),
        shape = shape,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (rewind.rewindAvailable) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                contentColor =
                    if (rewind.rewindAvailable) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            ),
        elevation =
            CardDefaults.cardElevation(
                defaultElevation = if (isMilestone) elevation + 2.dp else elevation,
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = cardHeight)) {
            // Every available card is built from that week's real content — a real
            // photo first, falling back to a per-rewind accent gradient (never flat
            // decorative color as the primary treatment). Pending cards stay neutral.
            Presence(visible = rewind.rewindAvailable, modifier = Modifier.matchParentSize(), axis = PresenceAxis.None) {
                ContentSwap(
                    targetState = rewind.heroImageUri,
                    modifier = Modifier.fillMaxSize(),
                    contentKey = { it != null },
                ) { heroImageUri ->
                    if (heroImageUri != null) {
                        Box(Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = heroImageUri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                            ImageScrimOverlay(
                                topAlpha = 0.5f,
                                bottomAlpha = 0.8f,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        val accent = rewindAccentColor(rewind.dominantActivity, rewind.rewindId.hashCode())
                        Box(Modifier.fillMaxSize()) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors =
                                                    listOf(
                                                        accent,
                                                        accent.copy(
                                                            red = accent.red * 0.7f,
                                                            green = accent.green * 0.7f,
                                                            blue = accent.blue * 0.7f,
                                                        ),
                                                    ),
                                            ),
                                        ),
                            )
                            ImageScrimOverlay(topAlpha = 0.55f, bottomAlpha = 0.25f, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
            RewindCoverCard(
                rewind = rewind,
                modifier = Modifier.fillMaxWidth().heightIn(min = cardHeight).padding(Spacing.lg),
            )
        }
    }
}

/**
 * Fallback content for the rare case when no rewind data is available.
 *
 * **Note**: This composable is currently unused in the new floating card design, as the screen
 * now always shows at least a placeholder card for the current week. However, it's retained
 * for potential future use cases or as a safety fallback.
 *
 * ## Original UX Intent:
 * - Encourages user engagement when no content is available
 * - Uses friendly, conversational tone ("Go live a little, will ya?")
 * - Provides clear call-to-action to create content
 *
 * ## Design Principles:
 * - **Encouraging tone**: Motivates rather than frustrates users
 * - **Clear action**: "Share something" button provides immediate next step
 * - **Centered layout**: Focuses attention on the message and action
 *
 * @param onTouchGrass Callback for the action button to start content creation
 * @param modifier Modifier for customizing the empty state container
 */
@Composable
fun EmptyRewindContent(
    onTouchGrass: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            Text(
                text = stringResource(Res.string.go_live_a_little_will_ya),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.headingText(),
            )
            Text(
                text = stringResource(Res.string.rewind_empty_description),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onTouchGrass) {
                Text(stringResource(Res.string.share_something))
            }
        }
    }
}

/**
 * Computes the start and end of the previous complete week, matching [GetWeekRewindUseCase].
 */
private fun selectedWeekBounds(
    period: RewindOverviewPeriod,
    weekStartDay: DayOfWeek,
    today: LocalDate,
): Pair<LocalDate, LocalDate> {
    val daysFromWeekStart = (today.dayOfWeek.ordinal - weekStartDay.ordinal + 7) % 7
    val startOfThisWeek = today.minus(daysFromWeekStart, DateTimeUnit.DAY)
    val startOfLastWeek = startOfThisWeek.minus(7, DateTimeUnit.DAY)
    val endOfLastWeek = startOfThisWeek.minus(1, DateTimeUnit.DAY)
    return if (period == RewindOverviewPeriod.ThisWeek) startOfThisWeek to today else startOfLastWeek to endOfLastWeek
}

@OptIn(ExperimentalUuidApi::class)
@Composable
@Preview
private fun RewindScreenPreview() {
    val lastId = Uuid.random()
    RewindScreenContent(
        state =
            RewindOverviewScreenUiState.NotReady(
                pastRewinds =
                    listOf(
                        RewindHistoryUiState(
                            uid = Uuid.random(),
                            title = "Caught up on sleep",
                            label = "Week 42",
                            startDate = LocalDate(2024, 10, 14),
                            endDate = LocalDate(2024, 10, 20),
                            message = "A quiet week, but yours nonetheless",
                        ),
                        RewindHistoryUiState(
                            uid = Uuid.random(),
                            title = "New coffee spot on 5th",
                            label = "Week 41",
                            startDate = LocalDate(2024, 10, 7),
                            endDate = LocalDate(2024, 10, 13),
                            message = "Moments worth remembering",
                        ),
                        RewindHistoryUiState(
                            uid = Uuid.random(),
                            title = "The one with the deadline",
                            label = "Week 40",
                            startDate = LocalDate(2024, 9, 30),
                            endDate = LocalDate(2024, 10, 6),
                            message = "Your mind's been busy",
                        ),
                        RewindHistoryUiState(
                            uid = lastId,
                            title = "Errands and leftovers",
                            label = "Week 39",
                            startDate = LocalDate(2024, 9, 23),
                            endDate = LocalDate(2024, 9, 29),
                            message = "Quality over quantity",
                        ),
                    ),
            ),
        onOpenRewind = {},
    )
}

@OptIn(ExperimentalUuidApi::class)
@Composable
@Preview
private fun FloatingCardListPreview() {
    val rewinds =
        listOf(
            RewindPreviewUiState(
                message = "Weaving this week's story...",
                rewindId = Uuid.random(),
                label = "This Week",
                title = "This week's story",
                start = LocalDate(2024, 11, 18),
                end = LocalDate(2024, 11, 24),
                rewindAvailable = false,
            ),
            RewindPreviewUiState(
                message = "Your week, captured",
                rewindId = Uuid.random(),
                label = "2024#44",
                title = "Rainy days and good reads",
                start = LocalDate(2024, 11, 1),
                end = LocalDate(2024, 11, 7),
                rewindAvailable = true,
                isViewed = false,
            ),
            RewindPreviewUiState(
                message = "A quiet week, but yours nonetheless",
                rewindId = Uuid.random(),
                label = "2024#43",
                title = "Just another week",
                start = LocalDate(2024, 10, 25),
                end = LocalDate(2024, 10, 31),
                rewindAvailable = true,
            ),
            RewindPreviewUiState(
                message = "Connections that matter",
                rewindId = Uuid.random(),
                label = "2024#42",
                title = "Dinner with the crew",
                start = LocalDate(2024, 10, 18),
                end = LocalDate(2024, 10, 24),
                rewindAvailable = true,
            ),
        )

    WorkspacePanel(Modifier.fillMaxSize(), containment = PanelContainment.Collection) {
        RewindCovers(
            rewinds = rewinds,
            listState = rememberLazyListState(),
            onOpenRewind = {},
        )
    }
}

/**
 * Flattens a [RewindHistoryUiState] into the [RewindPreviewUiState] form that
 * [FloatingRewindCard] renders. Historical rewinds are always available to view
 * (they wouldn't be in the list otherwise), so [RewindPreviewUiState.rewindAvailable]
 * is hardcoded to `true`.
 */
private fun RewindHistoryUiState.toPreview(): RewindPreviewUiState =
    RewindPreviewUiState(
        message = message,
        rewindId = uid,
        label = label,
        title = title,
        start = startDate,
        end = endDate,
        rewindAvailable = true,
        isViewed = isViewed,
        entryCount = entryCount,
        photoCount = photoCount,
        audioCount = audioCount,
        peopleCount = peopleCount,
        primaryLocation = primaryLocation,
        heroImageUri = heroImageUri,
        highlightedQuote = highlightedQuote,
        dominantActivity = dominantActivity,
        memories = memories,
        milestone = milestone,
        period = period,
        weatherContext = weatherContext,
        locationPath = locationPath,
        peopleHighlighted = peopleHighlighted,
        entryDayBuckets = entryDayBuckets,
    )
