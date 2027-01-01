@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.search.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.logdate.client.domain.search.DateRangeFilter
import app.logdate.client.domain.search.SearchFilters
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.repository.search.SearchResult
import app.logdate.client.repository.search.SearchResultDetail
import app.logdate.client.repository.search.SearchResultKey
import app.logdate.client.repository.search.SearchResultPreview
import app.logdate.client.repository.search.key
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.common.ClassicListItem
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.handwritingDelegate
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.search.SearchBarMaxWidth
import app.logdate.ui.search.UniversalSearchResultItem
import app.logdate.ui.search.UniversalSearchResultUiState
import app.logdate.ui.search.rememberSearchHighlightStyle
import app.logdate.ui.search.toUniversalSearchResultUiState
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import logdate.client.feature.search.generated.resources.Res
import logdate.client.feature.search.generated.resources.clear_search
import logdate.client.feature.search.generated.resources.search
import logdate.client.feature.search.generated.resources.search_action_actions_for
import logdate.client.feature.search.generated.resources.search_action_copy_text
import logdate.client.feature.search.generated.resources.search_action_open_day
import logdate.client.feature.search.generated.resources.search_action_share
import logdate.client.feature.search.generated.resources.search_empty_clear_filters
import logdate.client.feature.search.generated.resources.search_entries
import logdate.client.feature.search.generated.resources.search_filter_clear
import logdate.client.feature.search.generated.resources.search_filter_date_all_time
import logdate.client.feature.search.generated.resources.search_filter_date_this_month
import logdate.client.feature.search.generated.resources.search_filter_date_this_week
import logdate.client.feature.search.generated.resources.search_filter_date_this_year
import logdate.client.feature.search.generated.resources.search_filter_date_today
import logdate.client.feature.search.generated.resources.search_filter_type_journals
import logdate.client.feature.search.generated.resources.search_filter_type_notes
import logdate.client.feature.search.generated.resources.search_filter_type_people
import logdate.client.feature.search.generated.resources.search_filter_type_photos
import logdate.client.feature.search.generated.resources.search_filter_type_places
import logdate.client.feature.search.generated.resources.search_filter_type_postcards
import logdate.client.feature.search.generated.resources.search_filter_type_rewinds
import logdate.client.feature.search.generated.resources.search_filter_type_soundscapes
import logdate.client.feature.search.generated.resources.search_filter_type_stickers
import logdate.client.feature.search.generated.resources.search_filter_type_voice_notes
import logdate.client.feature.search.generated.resources.search_for_entries
import logdate.client.feature.search.generated.resources.search_no_results
import logdate.client.feature.search.generated.resources.search_recent_clear_all
import logdate.client.feature.search.generated.resources.search_recent_remove
import logdate.client.feature.search.generated.resources.search_recent_title
import logdate.client.feature.search.generated.resources.search_section_journals
import logdate.client.feature.search.generated.resources.search_section_notes
import logdate.client.feature.search.generated.resources.search_section_people
import logdate.client.feature.search.generated.resources.searching_entries
import logdate.client.ui.generated.resources.common_go_back
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

const val SEARCH_SCREEN_INPUT_ACCESSIBILITY_TAG = "search_screen_input"

/**
 * Universal search screen.
 *
 * Searches the content types included in this release. Shows recent searches when idle.
 */
@Composable
fun SearchScreen(
    onResultClick: (SearchResult) -> Unit,
    onResultOpenDay: (SearchResult) -> Unit,
    onGoBack: () -> Unit,
    onShareResult: ((SearchResult) -> Unit)? = null,
    initialQuery: String = "",
    initialTypeFtsValues: List<String> = emptyList(),
    initialDateRangeName: String = "",
    adaptive: Boolean = false,
    showPeople: Boolean = false,
    dayPreview: (@Composable (LocalDate, SearchResultKey?) -> Unit)? = null,
    placeMap: (@Composable (String, Double, Double, Modifier) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val searchState by viewModel.searchState.collectAsState()
    val resultDetails by viewModel.resultDetails.collectAsState()
    val narrowing by viewModel.narrowing.collectAsState()
    val narrowingOptions = remember(narrowing, showPeople) { buildNarrowingOptions(narrowing, showPeople) }
    val filters by viewModel.filters.collectAsState()
    val onRemoveRecent: (String) -> Unit = viewModel::removeRecentSearch
    val onClearAllRecents: () -> Unit = viewModel::clearRecentSearches

    LaunchedEffect(initialTypeFtsValues, initialDateRangeName) {
        if (filters == SearchFilters.Default) {
            initialTypeFtsValues
                .mapNotNull { fts -> SearchContentType.entries.firstOrNull { it.ftsValue == fts } }
                .forEach { viewModel.toggleContentType(it) }
            DateRangeFilter.entries
                .firstOrNull { it.name == initialDateRangeName }
                ?.let { viewModel.setDateRange(it) }
        }
    }

    SearchScreenContent(
        searchState = searchState,
        initialQuery = initialQuery,
        filters = filters,
        onQueryChange = viewModel::updateQuery,
        onCommitSearch = viewModel::commitSearch,
        onToggleType = viewModel::toggleContentType,
        onSetDateRange = viewModel::setDateRange,
        onClearFilters = viewModel::clearFilters,
        onRemoveRecent = onRemoveRecent,
        onClearAllRecents = onClearAllRecents,
        onResultClick = onResultClick,
        onResultOpenDay = onResultOpenDay,
        onShareResult = onShareResult,
        onGoBack = onGoBack,
        adaptive = adaptive,
        resultDetails = resultDetails,
        narrowingOptions = narrowingOptions,
        onTogglePerson = viewModel::togglePerson,
        onTogglePlace = viewModel::togglePlace,
        onToggleYear = viewModel::toggleYear,
        dayPreview = dayPreview,
        placeMap = placeMap,
        loadPreview = viewModel::loadPreview,
        modifier = modifier,
    )
}

/**
 * Stateless content for the universal search screen.
 *
 * Renders a search field at the top of the page with the results below it. Shows recent searches
 * when idle, a "no results" message when empty, or a ranked list of
 * [UniversalSearchResultItem]s when results are available.
 *
 * The field owns the words being searched for. It starts with [initialQuery], which a link or a
 * handed-over search fills in, and reports every change, its starting words included, to [onQueryChange].
 */
@Composable
fun SearchScreenContent(
    searchState: SearchScreenState,
    onQueryChange: (String) -> Unit,
    onCommitSearch: () -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onResultOpenDay: (SearchResult) -> Unit,
    onGoBack: () -> Unit,
    initialQuery: String = "",
    filters: SearchFilters = SearchFilters.Default,
    onToggleType: (SearchContentType) -> Unit = {},
    onSetDateRange: (DateRangeFilter) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onRemoveRecent: (String) -> Unit = {},
    onClearAllRecents: () -> Unit = {},
    onShareResult: ((SearchResult) -> Unit)? = null,
    adaptive: Boolean = false,
    resultDetails: Map<SearchResultKey, SearchResultDetail> = emptyMap(),
    narrowingOptions: SearchNarrowingOptions = SearchNarrowingOptions(),
    onTogglePerson: (Uuid) -> Unit = {},
    onTogglePlace: (Uuid) -> Unit = {},
    onToggleYear: (Int) -> Unit = {},
    dayPreview: (@Composable (LocalDate, SearchResultKey?) -> Unit)? = null,
    placeMap: (@Composable (String, Double, Double, Modifier) -> Unit)? = null,
    loadPreview: suspend (SearchResultKey) -> SearchResultPreview? = { null },
    modifier: Modifier = Modifier,
) {
    val textFieldState =
        rememberSaveable(saver = TextFieldState.Saver) {
            TextFieldState(initialText = initialQuery)
        }
    var sheetTarget by remember { mutableStateOf<SearchResult?>(null) }
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val fieldName = stringResource(Res.string.search)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collectLatest { onQueryChange(it) }
    }

    // The two adaptive panels use the whole window; everything else keeps a readable width.
    val contentWidth =
        if (adaptive && searchState is SearchScreenState.Results) {
            Modifier.fillMaxWidth()
        } else {
            Modifier.widthIn(max = SearchBarMaxWidth).fillMaxWidth()
        }
    SearchTypography {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxSize()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.statusBarsPadding()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = contentWidth.height(72.dp).padding(start = Spacing.xs, end = Spacing.sm),
                ) {
                    IconButton(onClick = onGoBack) {
                        Icon(
                            painter = PlatformIcons.back(),
                            contentDescription = stringResource(UiRes.string.common_go_back),
                        )
                    }
                    TextField(
                        state = textFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.titleMedium,
                        placeholder = {
                            Text(
                                stringResource(Res.string.search_entries),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { onCommitSearch() },
                        trailingIcon = {
                            Presence(visible = textFieldState.text.isNotEmpty(), axis = PresenceAxis.None) {
                                IconButton(onClick = { textFieldState.clearText() }) {
                                    Icon(
                                        painter = PlatformIcons.close(),
                                        contentDescription = stringResource(Res.string.clear_search),
                                    )
                                }
                            }
                        },
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .handwritingDelegate()
                                .testTag(SEARCH_SCREEN_INPUT_ACCESSIBILITY_TAG)
                                .semantics {
                                    contentDescription = fieldName
                                },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(modifier = contentWidth.weight(1f)) {
                    SearchBodyContent(
                        searchState = searchState,
                        filters = filters,
                        onToggleType = onToggleType,
                        onSetDateRange = onSetDateRange,
                        onClearFilters = onClearFilters,
                        onQueryChange = { query ->
                            textFieldState.setTextAndPlaceCursorAtEnd(query)
                            // The field reports this too, but only after a search that is recorded right away.
                            onQueryChange(query)
                        },
                        onCommitSearch = onCommitSearch,
                        onRemoveRecent = onRemoveRecent,
                        onClearAllRecents = onClearAllRecents,
                        onResultClick = onResultClick,
                        onLongClickResult = { result -> sheetTarget = result },
                        onOpenDay = onResultOpenDay,
                        adaptive = adaptive,
                        resultDetails = resultDetails,
                        narrowingOptions = narrowingOptions,
                        onTogglePerson = onTogglePerson,
                        onTogglePlace = onTogglePlace,
                        onToggleYear = onToggleYear,
                        dayPreview = dayPreview,
                        placeMap = placeMap,
                        loadPreview = loadPreview,
                    )
                }
            }
        }
    }

    sheetTarget?.let { target ->
        ResultActionsSheet(
            result = target,
            onDismiss = { sheetTarget = null },
            onOpenDay = {
                onResultOpenDay(target)
                sheetTarget = null
            },
            onCopyText = {
                val text = target.content
                coroutineScope.launch { clipboard.setClipEntry(plainTextClipEntry(text)) }
                sheetTarget = null
            },
            onShare =
                onShareResult?.let {
                    {
                        it(target)
                        sheetTarget = null
                    }
                },
        )
    }
}

/**
 * Renders the body of the search screen below the SearchBar / FilterChipRow.
 */
@Composable
private fun SearchBodyContent(
    searchState: SearchScreenState,
    filters: SearchFilters,
    onToggleType: (SearchContentType) -> Unit,
    onSetDateRange: (DateRangeFilter) -> Unit,
    onClearFilters: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCommitSearch: () -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearAllRecents: () -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onLongClickResult: (SearchResult) -> Unit,
    onOpenDay: (SearchResult) -> Unit,
    adaptive: Boolean,
    resultDetails: Map<SearchResultKey, SearchResultDetail>,
    narrowingOptions: SearchNarrowingOptions,
    onTogglePerson: (Uuid) -> Unit,
    onTogglePlace: (Uuid) -> Unit,
    onToggleYear: (Int) -> Unit,
    dayPreview: (@Composable (LocalDate, SearchResultKey?) -> Unit)?,
    placeMap: (@Composable (String, Double, Double, Modifier) -> Unit)?,
    loadPreview: suspend (SearchResultKey) -> SearchResultPreview?,
) {
    val adaptiveResults = (searchState as? SearchScreenState.Results)?.takeIf { adaptive }
    ContentSwap(
        targetState = adaptiveResults,
        modifier = Modifier.fillMaxSize(),
        contentKey = { it != null },
        label = "SearchBody",
    ) { results ->
        if (results != null) {
            AdaptiveSearchBody(
                results = results.results,
                details = resultDetails,
                narrowing = narrowingOptions,
                actions =
                    AdaptiveSearchActions(
                        onResultClick = { result ->
                            onCommitSearch()
                            onResultClick(result)
                        },
                        onResultLongClick = onLongClickResult,
                        onOpenDay = onOpenDay,
                        onToggleType = onToggleType,
                        onTogglePerson = onTogglePerson,
                        onTogglePlace = onTogglePlace,
                        onToggleYear = onToggleYear,
                        onClearNarrowing = onClearFilters,
                    ),
                dayPreview = dayPreview,
                placeMap = placeMap,
                loadPreview = loadPreview,
            )
        } else {
            FoldableBookLayout(
                modifier = Modifier.fillMaxSize(),
                minPaneWidth = 320.dp,
                startPane = {
                    ContentSwap(targetState = adaptive, modifier = Modifier.fillMaxSize(), label = "SearchContextPane") { narrowing ->
                        if (narrowing) {
                            SearchNarrowing(
                                options = narrowingOptions,
                                layout = SearchNarrowingLayout.Panel,
                                onToggleType = onToggleType,
                                onTogglePerson = onTogglePerson,
                                onTogglePlace = onTogglePlace,
                                onToggleYear = onToggleYear,
                                onClear = onClearFilters,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            SearchContextPane(
                                searchState = searchState,
                                filters = filters,
                                onToggleType = onToggleType,
                                onSetDateRange = onSetDateRange,
                                onClearFilters = onClearFilters,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
                endPane = {
                    SearchStateContent(
                        searchState = searchState,
                        filters = filters,
                        onQueryChange = onQueryChange,
                        onCommitSearch = onCommitSearch,
                        onClearFilters = onClearFilters,
                        onRemoveRecent = onRemoveRecent,
                        onClearAllRecents = onClearAllRecents,
                        onResultClick = onResultClick,
                        onLongClickResult = onLongClickResult,
                        resultDetails = resultDetails,
                    )
                },
                standardContent = {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ContentSwap(targetState = adaptive, label = "SearchFilterRow") { narrowing ->
                            if (narrowing) {
                                SearchNarrowing(
                                    options = narrowingOptions,
                                    layout = SearchNarrowingLayout.Row,
                                    onToggleType = onToggleType,
                                    onTogglePerson = onTogglePerson,
                                    onTogglePlace = onTogglePlace,
                                    onToggleYear = onToggleYear,
                                    onClear = onClearFilters,
                                )
                            } else {
                                FilterChipRow(
                                    filters = filters,
                                    onToggleType = onToggleType,
                                    onSetDateRange = onSetDateRange,
                                    onClearFilters = onClearFilters,
                                )
                            }
                        }
                        SearchStateContent(
                            searchState = searchState,
                            filters = filters,
                            onQueryChange = onQueryChange,
                            onCommitSearch = onCommitSearch,
                            onClearFilters = onClearFilters,
                            onRemoveRecent = onRemoveRecent,
                            onClearAllRecents = onClearAllRecents,
                            onResultClick = onResultClick,
                            onLongClickResult = onLongClickResult,
                            resultDetails = resultDetails,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun SearchContextPane(
    searchState: SearchScreenState,
    filters: SearchFilters,
    onToggleType: (SearchContentType) -> Unit,
    onSetDateRange: (DateRangeFilter) -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FilterChipRow(
            filters = filters,
            onToggleType = onToggleType,
            onSetDateRange = onSetDateRange,
            onClearFilters = onClearFilters,
        )
        SearchContextSummary(
            searchState = searchState,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        )
    }
}

@Composable
private fun SearchContextSummary(
    searchState: SearchScreenState,
    modifier: Modifier = Modifier,
) {
    val summary =
        when (searchState) {
            is SearchScreenState.Idle -> stringResource(Res.string.search_for_entries)
            is SearchScreenState.Searching -> stringResource(Res.string.searching_entries)
            is SearchScreenState.Empty -> stringResource(Res.string.search_no_results, searchState.query)
            is SearchScreenState.Results -> stringResource(Res.string.search_entries)
        }
    Text(
        text = summary,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * Renders the body state for the search screen.
 */
@Composable
private fun SearchStateContent(
    searchState: SearchScreenState,
    filters: SearchFilters,
    onQueryChange: (String) -> Unit,
    onCommitSearch: () -> Unit,
    onClearFilters: () -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearAllRecents: () -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onLongClickResult: (SearchResult) -> Unit,
    resultDetails: Map<SearchResultKey, SearchResultDetail>,
) {
    ContentSwap(
        targetState = searchState,
        modifier = Modifier.fillMaxSize(),
        contentKey = { it::class },
        label = "SearchState",
    ) { state ->
        when (state) {
            is SearchScreenState.Idle -> {
                RecentSearchesList(
                    recentSearches = state.recentSearches,
                    onSelectRecent = { query -> onQueryChange(query) },
                    onRemoveRecent = onRemoveRecent,
                    onClearAllRecents = onClearAllRecents,
                )
            }

            is SearchScreenState.Searching -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                    modifier = Modifier.fillMaxSize().padding(top = Spacing.xxl),
                ) {
                    LoadingIndicator()
                    Text(
                        text = stringResource(Res.string.searching_entries),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is SearchScreenState.Empty -> {
                val anyFilterActive =
                    filters.contentTypes != null || filters.dateRange != DateRangeFilter.AllTime
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg, Alignment.Top),
                    modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.lg).padding(top = Spacing.xxl),
                ) {
                    Text(
                        text = stringResource(Res.string.search_no_results, state.query),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.headingText(),
                    )
                    Presence(visible = anyFilterActive) {
                        AssistChip(
                            onClick = onClearFilters,
                            label = { Text(stringResource(Res.string.search_empty_clear_filters)) },
                            leadingIcon = {
                                Icon(
                                    painter = PlatformIcons.filterOff(),
                                    contentDescription = null,
                                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                                )
                            },
                        )
                    }
                }
            }

            is SearchScreenState.Results -> {
                val highlightStyle = rememberSearchHighlightStyle()
                val groupedRows =
                    remember(state.results, highlightStyle) {
                        sectionSearchResults(state.results).map { (section, items) ->
                            section to
                                items.map { result ->
                                    SearchResultRow(
                                        result = result,
                                        uiState = result.toUniversalSearchResultUiState(highlightStyle),
                                    )
                                }
                        }
                    }
                // Cap reading width on tablets / desktop / unfolded foldables so result rows stay
                // scannable instead of stretching to a 1200dp line. Phones at compact width fall
                // under the cap and use the full screen.
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = Spacing.lg),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = SearchBarMaxWidth),
                    ) {
                        groupedRows.forEach { (section, sectionRows) ->
                            stickyHeader(key = "header_${section.name}") {
                                SectionHeader(section)
                            }
                            items(
                                items = sectionRows,
                                key = { it.uiState.id },
                            ) { resultRow ->
                                SearchResultListItem(
                                    state = resultRow.uiState,
                                    result = resultRow.result,
                                    detail = resultDetails[resultRow.result.key],
                                    onClick = {
                                        onCommitSearch()
                                        onResultClick(resultRow.result)
                                    },
                                    onLongClick = { onLongClickResult(resultRow.result) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class SearchResultRow(
    val result: SearchResult,
    val uiState: UniversalSearchResultUiState,
)

/**
 * Bottom-sheet menu of secondary actions for a search result, opened by long-press or right-
 * click. Share is gated on the host wiring up [onShare] (Android wires up an `ACTION_SEND`
 * intent in [`MainActivity`]; other platforms omit it).
 */
@Composable
private fun ResultActionsSheet(
    result: SearchResult,
    onDismiss: () -> Unit,
    onOpenDay: () -> Unit,
    onCopyText: () -> Unit,
    onShare: (() -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    PlatformSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.lg),
        ) {
            Text(
                text = stringResource(Res.string.search_action_actions_for),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
            ClassicListItem(
                headlineContent = { Text(stringResource(Res.string.search_action_open_day)) },
                leadingContent = {
                    Icon(painter = PlatformIcons.calendar(), contentDescription = null)
                },
                modifier = Modifier.clickableButton { onOpenDay() },
            )
            Presence(visible = result.content.isNotBlank()) {
                ClassicListItem(
                    headlineContent = { Text(stringResource(Res.string.search_action_copy_text)) },
                    leadingContent = {
                        Icon(painter = PlatformIcons.copy(), contentDescription = null)
                    },
                    modifier = Modifier.clickableButton { onCopyText() },
                )
            }
            Presence(value = onShare) { share ->
                ClassicListItem(
                    headlineContent = { Text(stringResource(Res.string.search_action_share)) },
                    leadingContent = {
                        Icon(painter = PlatformIcons.share(), contentDescription = null)
                    },
                    modifier = Modifier.clickableButton { share() },
                )
            }
        }
    }
}

/**
 * Sticky section header above each [ResultDateBucket] in the result list.
 *
 * Tonal surface so it remains visible when sticky, and so successive headers don't visually
 * blend into the rows above and below them.
 */
@Composable
private fun SectionHeader(section: SearchSection) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(section.labelKey()),
            style = MaterialTheme.typography.titleMedium,
            modifier =
                Modifier
                    .headingText()
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = Spacing.lg),
        )
    }
}

private fun SearchSection.labelKey(): StringResource =
    when (this) {
        SearchSection.Journals -> Res.string.search_section_journals
        SearchSection.People -> Res.string.search_section_people
        SearchSection.Notes -> Res.string.search_section_notes
    }

/**
 * Sticky filter chip row above the search results.
 *
 * Date-range chips are single-select; type chips are multi-select. A "Clear filters"
 * [AssistChip] only appears when at least one filter is active.
 */
@Composable
private fun FilterChipRow(
    filters: SearchFilters,
    onToggleType: (SearchContentType) -> Unit,
    onSetDateRange: (DateRangeFilter) -> Unit,
    onClearFilters: () -> Unit,
) {
    val anyFilterActive =
        filters.contentTypes != null || filters.dateRange != DateRangeFilter.AllTime
    val selectedColors =
        FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    LazyRow(
        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (anyFilterActive) {
            item(key = "clear") {
                AssistChip(
                    onClick = onClearFilters,
                    label = { Text(stringResource(Res.string.search_filter_clear)) },
                    leadingIcon = {
                        Icon(
                            painter = PlatformIcons.filterOff(),
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
            }
        }
        items(items = DateRangeFilter.entries, key = { "date_${it.name}" }) { range ->
            FilterChip(
                selected = filters.dateRange == range,
                onClick = { onSetDateRange(range) },
                label = { Text(stringResource(range.labelKey())) },
                leadingIcon = selectedIcon(filters.dateRange == range),
                colors = selectedColors,
            )
        }
        items(items = SearchContentType.entries.filter { it in launchSearchContentTypes }, key = { "type_${it.ftsValue}" }) { type ->
            FilterChip(
                selected = filters.contentTypes?.contains(type) == true,
                onClick = { onToggleType(type) },
                label = { Text(stringResource(type.labelKey())) },
                leadingIcon = selectedIcon(filters.contentTypes?.contains(type) == true),
                colors = selectedColors,
            )
        }
    }
}

/** The check mark a chosen chip shows, or nothing for one that is not chosen. */
private fun selectedIcon(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) {
        { Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
    } else {
        null
    }

private fun DateRangeFilter.labelKey(): StringResource =
    when (this) {
        DateRangeFilter.AllTime -> Res.string.search_filter_date_all_time
        DateRangeFilter.Today -> Res.string.search_filter_date_today
        DateRangeFilter.ThisWeek -> Res.string.search_filter_date_this_week
        DateRangeFilter.ThisMonth -> Res.string.search_filter_date_this_month
        DateRangeFilter.ThisYear -> Res.string.search_filter_date_this_year
    }

internal fun SearchContentType.labelKey(): StringResource =
    when (this) {
        SearchContentType.TEXT_NOTE -> Res.string.search_filter_type_notes
        SearchContentType.TRANSCRIPTION -> Res.string.search_filter_type_voice_notes
        SearchContentType.JOURNAL -> Res.string.search_filter_type_journals
        SearchContentType.MEDIA_CAPTION -> Res.string.search_filter_type_photos
        SearchContentType.PLACE -> Res.string.search_filter_type_places
        SearchContentType.REWIND -> Res.string.search_filter_type_rewinds
        SearchContentType.STICKER -> Res.string.search_filter_type_stickers
        SearchContentType.POSTCARD -> Res.string.search_filter_type_postcards
        SearchContentType.AMBIENT_SOUND -> Res.string.search_filter_type_soundscapes
        SearchContentType.PERSON -> Res.string.search_filter_type_people
    }

@Composable
private fun RecentSearchesList(
    recentSearches: List<String>,
    onSelectRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearAllRecents: () -> Unit,
) {
    ContentSwap(targetState = recentSearches, contentKey = { it.isEmpty() }, label = "RecentSearches") { recents ->
        if (recents.isEmpty()) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().padding(top = Spacing.xxl),
            ) {
                Text(
                    text = stringResource(Res.string.search_for_entries),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                item(key = "recents_clear_all") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = Spacing.lg, end = Spacing.sm),
                    ) {
                        Text(
                            text = stringResource(Res.string.search_recent_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.headingText(),
                        )
                        TextButton(onClick = onClearAllRecents) {
                            Text(stringResource(Res.string.search_recent_clear_all))
                        }
                    }
                }
                items(items = recents, key = { "recent_$it" }) { query ->
                    ClassicListItem(
                        headlineContent = { Text(query) },
                        leadingContent = {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(painter = PlatformIcons.history(), contentDescription = null)
                                }
                            }
                        },
                        trailingContent = {
                            IconButton(onClick = { onRemoveRecent(query) }) {
                                Icon(
                                    painter = PlatformIcons.close(),
                                    contentDescription =
                                        stringResource(Res.string.search_recent_remove, query),
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickableButton { onSelectRecent(query) },
                    )
                }
            }
        }
    }
}
