@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.feature.library.ui.add.LibraryAddOutcomes
import app.logdate.feature.library.ui.add.LibraryAddProgressPill
import app.logdate.feature.library.ui.add.LibraryAddViewModel
import app.logdate.feature.library.ui.add.LibraryDropHint
import app.logdate.feature.library.ui.add.addDropped
import app.logdate.feature.library.ui.add.belongsInLibrary
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryKindMenu
import app.logdate.feature.library.ui.arrange.LibraryOrder
import app.logdate.feature.library.ui.arrange.LibraryOrderMenu
import app.logdate.feature.library.ui.arrange.LocalHandwrittenPages
import app.logdate.feature.library.ui.pick.LibraryPickOutcomes
import app.logdate.feature.library.ui.pick.LibraryPickViewModel
import app.logdate.feature.library.ui.pick.libraryPickActions
import app.logdate.feature.library.ui.pick.photoIds
import app.logdate.feature.library.ui.pick.pickedItems
import app.logdate.feature.library.ui.pick.problemText
import app.logdate.feature.library.ui.pick.progressText
import app.logdate.ui.adaptive.HingeAwareBottomBar
import app.logdate.ui.common.DroppedItems
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.SelectionAction
import app.logdate.ui.common.SelectionBar
import app.logdate.ui.common.dropHighlight
import app.logdate.ui.common.dropTarget
import app.logdate.ui.common.rememberMultiSelectState
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.CoverWorkspaceNavigation
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import app.logdate.ui.workspace.LocalWorkspaceHosted
import app.logdate.ui.workspace.LocalWorkspacePane
import app.logdate.ui.workspace.LocalWorkspaceSearchAction
import app.logdate.ui.workspace.PanelContainment
import app.logdate.ui.workspace.WorkspacePane
import app.logdate.ui.workspace.WorkspacePanel
import app.logdate.ui.workspace.WorkspaceSearchActionScope
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_new_postcard
import logdate.client.feature.library.generated.resources.search_library
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

/**
 * Stateful Library screen that injects the ViewModels and lists media in the panel it is given.
 *
 * @param onOpenCanvas Opens a finished postcard or carousel.
 * @param onNewPostcard Opens an empty postcard.
 * @param onAddPhotos Lets the person choose photos to add. Give them to [addViewModel].
 * @param onWriteAbout Opens a new entry with these files attached, in the order they were picked.
 * @param onMakePostcard Opens a new postcard with these photos on it, in the order they were picked.
 * @param onMakeCarousel Opens a new carousel with these photos on it, in the order they were picked.
 * @param onCreateJournal Offered while picking a journal when there is none yet.
 * @param openItem The item that is open. The grid marks it while it is beside the grid.
 * @param onFillOtherHalf Called with the newest item to show on the half the grid leaves empty. Null
 *   unless the device is half folded with room for both.
 */
@Composable
fun LibraryScreen(
    onOpenMediaDetail: (Uuid) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenCanvas: (Uuid) -> Unit = {},
    onNewPostcard: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
    onAddPhotos: (() -> Unit)? = null,
    onWriteAbout: ((List<String>) -> Unit)? = null,
    onCreateJournal: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
    pickViewModel: LibraryPickViewModel = koinViewModel(),
    addViewModel: LibraryAddViewModel = koinViewModel(),
    openItem: Uuid? = null,
    onFillOtherHalf: ((Uuid) -> Unit)? = null,
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val photoSize by viewModel.photoSize.collectAsStateWithLifecycle()
    val shrinksWhenFast by viewModel.shrinksWhenFast.collectAsStateWithLifecycle()
    val pickState by pickViewModel.uiState.collectAsStateWithLifecycle()
    val addState by addViewModel.uiState.collectAsStateWithLifecycle()
    val addMessages = remember { SnackbarHostState() }
    val picks = rememberMultiSelectState()
    LaunchedEffect(picks.selectedIds) { pickViewModel.clearProblem() }

    fun leaveWith(open: (List<Uuid>) -> Unit): (List<LibraryMediaItem>) -> Unit =
        { picked ->
            picks.clear()
            open(picked.photoIds())
        }

    val newest = remember(state) { state.newestItem() }
    val fillOtherHalf by rememberUpdatedState(onFillOtherHalf)
    LaunchedEffect(newest != null, onFillOtherHalf != null) {
        if (newest != null) fillOtherHalf?.invoke(newest)
    }

    LaunchedEffect(addState.itemToShow) {
        // What was just added may be of another kind than the one on show.
        if (addState.itemToShow != null) viewModel.showKind(null)
    }

    CompositionLocalProvider(LocalHandwrittenPages provides viewModel.handwrittenPages) {
        LibraryScreenContent(
            state = state,
            onItemClick = onOpenMediaDetail,
            onOpenSearch = onOpenSearch,
            onOpenCanvas = onOpenCanvas,
            onNewPostcard = onNewPostcard,
            onRetry = viewModel::retry,
            modifier = modifier,
            onAddPhotos = onAddPhotos,
            picks = picks,
            pickActions = { picked ->
                libraryPickActions(
                    picked = picked,
                    onShare = if (pickViewModel.canShare) pickViewModel::share else null,
                    onWrite = if (onWriteAbout != null) pickViewModel::writeAbout else null,
                    onAddToJournal = pickViewModel::openJournals,
                    onMakePostcard = onMakePostcard?.let(::leaveWith),
                    onMakeCarousel = onMakeCarousel?.let(::leaveWith),
                )
            },
            pickProgress = pickState.progressText(),
            pickProblem = pickState.problemText(),
            photoSize = photoSize ?: LibraryPhotoSize.Medium,
            shrinksWhenFast = shrinksWhenFast,
            onPhotoSizeChange = viewModel::setPhotoSize,
            openItem = openItem.takeIf { LocalWorkspacePane.current == WorkspacePane.List },
            itemToShow = addState.itemToShow,
            onItemShown = addViewModel::onItemShown,
            onDrop = addViewModel::addDropped,
            addProgress = addState.progress,
            messages = addMessages,
            onOrderChange = viewModel::arrangeBy,
            onKindChange = viewModel::showKind,
            onMakeSticker = onMakeSticker,
        )
    }
    LibraryAddOutcomes(addState.outcome, addMessages, addViewModel::undo, addViewModel::show, addViewModel::onOutcomeShown)
    LibraryPickOutcomes(pickState, pickViewModel, picks, onWriteAbout, onCreateJournal)
}

/**
 * Stateless library overview layout.
 *
 * Contributes the library search action to the shared workspace header and lists media in a
 * collection panel. Follows the same layout strategy as the journals overview screen.
 *
 * While anything is picked, a bar with [pickActions] floats over the bottom of the grid. On a phone
 * it takes the navigation bar's place. Back, Escape and the bar's close button unpick everything.
 *
 * @param picks What is picked, by item id.
 * @param pickActions The actions for the picked items, which arrive in the order they were picked.
 * @param pickProgress What is happening to the picked items, or null when nothing is.
 * @param pickProblem Why the last action did not finish, and what to do about it.
 * @param photoSize How big photos are drawn.
 * @param shrinksWhenFast Whether photos shrink to months and years during a fast scroll.
 * @param openItem The item open beside the grid, which marks it and keeps it in view.
 * @param itemToShow An item, or an entry that holds one, to scroll to as soon as it is in the grid.
 * @param onDrop Takes files dropped from another app, and answers whether there were any. Null when
 *   nothing can be dropped here.
 * @param addProgress How far along adding files is, or null when none are being added.
 * @param messages Where to say what became of files that were added.
 * @param onOrderChange Asks for another order. The menus above the grid show the one in the state.
 * @param onKindChange Asks to show only one kind, or everything when it is null.
 * @param dropIsOver Whether files that can be added are being dragged over the Library.
 */
@Composable
fun LibraryScreenContent(
    state: LibraryUiState,
    onItemClick: (Uuid) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenCanvas: (Uuid) -> Unit = {},
    onNewPostcard: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
    onAddPhotos: (() -> Unit)? = null,
    picks: MultiSelectState = rememberMultiSelectState(),
    pickActions: @Composable (picked: List<LibraryMediaItem>) -> List<SelectionAction> = { emptyList() },
    pickProgress: String? = null,
    pickProblem: String? = null,
    photoSize: LibraryPhotoSize = LibraryPhotoSize.Medium,
    shrinksWhenFast: Boolean = true,
    onPhotoSizeChange: (LibraryPhotoSize) -> Unit = {},
    openItem: Uuid? = null,
    itemToShow: Uuid? = null,
    onItemShown: (Uuid) -> Unit = {},
    onDrop: ((DroppedItems) -> Boolean)? = null,
    addProgress: AddMediaProgress? = null,
    messages: SnackbarHostState = remember { SnackbarHostState() },
    dropIsOver: MutableState<Boolean> = remember { mutableStateOf(false) },
    onOrderChange: (LibraryOrder) -> Unit = {},
    onKindChange: (LibraryKind?) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val openSearch = LocalWorkspaceSearchAction.current ?: onOpenSearch
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (!LocalWorkspaceHosted.current) {
        WorkspaceSearchActionScope(stringResource(Res.string.search_library), openSearch)
    }
    val bottomInset = LocalWorkspaceBottomInset.current
    val picked = remember(state, picks.selectedIds) { state.pickedItems(picks.selectedIds) }
    val canvases = remember(state) { state.canvasIds() }
    var pickBarHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(state, picks.selectedIds) {
        // Everything that was picked has since left the Library, so a tap opens items again.
        if (state is LibraryUiState.Content && picked.isEmpty()) picks.clear()
    }
    CoverWorkspaceNavigation(picked.isNotEmpty())
    PlatformBackHandler(enabled = picked.isNotEmpty(), onBack = picks::clear)
    val dropModifier =
        Modifier.dropTarget(
            accepts = { onDrop != null && it.belongsInLibrary() },
            onActiveChanged = { dropIsOver.value = it },
            onDrop = { onDrop?.invoke(it) == true },
        )
    WorkspacePanel(modifier, containment = PanelContainment.Collection) {
        Box(
            Modifier
                .fillMaxSize()
                .then(dropModifier)
                .dropHighlight(dropIsOver.value, MaterialTheme.shapes.large)
                .clearOnEscape(picks),
        ) {
            Column(Modifier.fillMaxSize()) {
                FlowRow(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
                ) {
                    // Another order or kind would take picked things off the screen, so both wait.
                    val canArrange = picked.isEmpty()
                    val menus = (state as? LibraryUiState.Content)?.menus
                    Presence(value = menus, axis = PresenceAxis.Fade) {
                        LibraryOrderMenu(it, photoSize, onOrderChange, onPhotoSizeChange, enabled = canArrange)
                    }
                    Presence(value = menus?.takeIf { it.kinds.size > 1 }, axis = PresenceAxis.Horizontal) {
                        LibraryKindMenu(it, onKindChange, enabled = canArrange)
                    }
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (onNewPostcard != null) {
                        AssistChip(onClick = onNewPostcard, label = { Text(stringResource(Res.string.library_new_postcard)) })
                    }
                }
                LibraryPanel(
                    state = state,
                    onItemClick = { id -> if (id in canvases) onOpenCanvas(id) else onItemClick(id) },
                    onRetry = onRetry,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onAddPhotos = onAddPhotos,
                    picks = picks,
                    bottomClearance = bottomInset + if (picked.isEmpty()) 0.dp else with(LocalDensity.current) { pickBarHeight.toDp() },
                    photoSize = photoSize,
                    shrinksWhenFast = shrinksWhenFast,
                    onPhotoSizeChange = onPhotoSizeChange,
                    openItem = openItem,
                    itemToShow = itemToShow,
                    onItemShown = onItemShown,
                    onMakeSticker = onMakeSticker,
                )
            }
            HingeAwareBottomBar(Modifier.padding(bottom = bottomInset)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SnackbarHost(messages)
                    Presence(visible = dropIsOver.value) { LibraryDropHint() }
                    Presence(value = addProgress.takeIf { !dropIsOver.value }) { LibraryAddProgressPill(it) }
                    Presence(value = picked.takeIf { it.isNotEmpty() }, axis = PresenceAxis.None) { shown ->
                        SelectionBar(
                            count = shown.size,
                            actions = pickActions(shown),
                            onClear = picks::clear,
                            modifier = Modifier.onSizeChanged { pickBarHeight = it.height },
                            progress = pickProgress,
                            problem = pickProblem,
                        )
                    }
                }
            }
        }
    }
}

/** The newest photo or video, or the newest recording when there is nothing else. */
private fun LibraryUiState.newestItem(): Uuid? {
    val items = items().filter { it.canvas == null && it.sticker == null }
    return (items.filter { !it.isAudio }.maxByOrNull { it.timestamp } ?: items.maxByOrNull { it.timestamp })?.uid
}

private fun LibraryUiState.canvasIds(): Set<Uuid> = items().filter { it.canvas != null }.mapTo(HashSet()) { it.uid }

private fun LibraryUiState.items(): List<LibraryMediaItem> = (this as? LibraryUiState.Content)?.groups.orEmpty().flatMap { it.items }

private fun Modifier.clearOnEscape(picks: MultiSelectState): Modifier =
    onPreviewKeyEvent { event ->
        val clears = picks.hasSelection && event.key == Key.Escape && event.type == KeyEventType.KeyDown
        if (clears) picks.clear()
        clears
    }
