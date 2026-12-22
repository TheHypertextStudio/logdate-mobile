@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.logdate.feature.library.ui.pick.LibraryPickOutcomes
import app.logdate.feature.library.ui.pick.LibraryPickViewModel
import app.logdate.feature.library.ui.pick.libraryPickActions
import app.logdate.feature.library.ui.pick.photoIds
import app.logdate.feature.library.ui.pick.pickedItems
import app.logdate.feature.library.ui.pick.problemText
import app.logdate.feature.library.ui.pick.progressText
import app.logdate.ui.adaptive.HingeAwareBottomBar
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.SelectionAction
import app.logdate.ui.common.SelectionBar
import app.logdate.ui.common.rememberMultiSelectState
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.CoverWorkspaceNavigation
import app.logdate.ui.workspace.LocalWorkspaceHosted
import app.logdate.ui.workspace.LocalWorkspaceSearchAction
import app.logdate.ui.workspace.PanelContainment
import app.logdate.ui.workspace.WorkspacePanel
import app.logdate.ui.workspace.WorkspaceSearchActionScope
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_postcards
import logdate.client.feature.library.generated.resources.search_library
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

/**
 * Stateful Library screen that injects the ViewModels and lists media in the panel it is given.
 *
 * @param onWriteAbout Opens a new entry with these files attached, in the order they were picked.
 * @param onMakePostcard Opens a new postcard with these photos on it, in the order they were picked.
 * @param onMakeCarousel Opens a new carousel with these photos on it, in the order they were picked.
 * @param onCreateJournal Offered while picking a journal when there is none yet.
 */
@Composable
fun LibraryScreen(
    onOpenMediaDetail: (Uuid) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenPostcards: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
    onAddPhotos: (() -> Unit)? = null,
    onWriteAbout: ((List<String>) -> Unit)? = null,
    onCreateJournal: (() -> Unit)? = null,
    onMakePostcard: ((List<Uuid>) -> Unit)? = null,
    onMakeCarousel: ((List<Uuid>) -> Unit)? = null,
    pickViewModel: LibraryPickViewModel = koinViewModel(),
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val photoSize by viewModel.photoSize.collectAsStateWithLifecycle()
    val pickState by pickViewModel.uiState.collectAsStateWithLifecycle()
    val picks = rememberMultiSelectState()
    LaunchedEffect(picks.selectedIds) { pickViewModel.clearProblem() }

    fun leaveWith(open: (List<Uuid>) -> Unit): (List<LibraryMediaItem>) -> Unit =
        { picked ->
            picks.clear()
            open(picked.photoIds())
        }

    LibraryScreenContent(
        state = state,
        onItemClick = onOpenMediaDetail,
        onOpenSearch = onOpenSearch,
        onOpenPostcards = onOpenPostcards,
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
        onPhotoSizeChange = viewModel::setPhotoSize,
        onMakeSticker = onMakeSticker,
    )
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
 */
@Composable
fun LibraryScreenContent(
    state: LibraryUiState,
    onItemClick: (Uuid) -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenPostcards: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
    onAddPhotos: (() -> Unit)? = null,
    picks: MultiSelectState = rememberMultiSelectState(),
    pickActions: @Composable (picked: List<LibraryMediaItem>) -> List<SelectionAction> = { emptyList() },
    pickProgress: String? = null,
    pickProblem: String? = null,
    photoSize: LibraryPhotoSize = LibraryPhotoSize.Medium,
    onPhotoSizeChange: (LibraryPhotoSize) -> Unit = {},
    onMakeSticker: ((sourceUri: String, sourceNoteId: Uuid?) -> Unit)? = null,
) {
    val openSearch = LocalWorkspaceSearchAction.current ?: onOpenSearch
    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (!LocalWorkspaceHosted.current) {
        WorkspaceSearchActionScope(stringResource(Res.string.search_library), openSearch)
    }
    val picked = remember(state, picks.selectedIds) { state.pickedItems(picks.selectedIds) }
    var pickBarHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(state, picks.selectedIds) {
        // Everything that was picked has since left the Library, so a tap opens items again.
        if (state is LibraryUiState.Content && picked.isEmpty()) picks.clear()
    }
    CoverWorkspaceNavigation(picked.isNotEmpty())
    PlatformBackHandler(enabled = picked.isNotEmpty(), onBack = picks::clear)
    WorkspacePanel(modifier, containment = PanelContainment.Collection) {
        Box(Modifier.fillMaxSize().clearOnEscape(picks)) {
            Column(Modifier.fillMaxSize()) {
                @StaticBranch(StaticBranchReason.OptionalSlot)
                if (onOpenPostcards != null) {
                    AssistChip(
                        onClick = onOpenPostcards,
                        label = { Text(stringResource(Res.string.library_postcards)) },
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                }
                LibraryPanel(
                    state = state,
                    onItemClick = onItemClick,
                    onRetry = onRetry,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onAddPhotos = onAddPhotos,
                    picks = picks,
                    bottomClearance = if (picked.isEmpty()) 0.dp else with(LocalDensity.current) { pickBarHeight.toDp() },
                    photoSize = photoSize,
                    onPhotoSizeChange = onPhotoSizeChange,
                    onMakeSticker = onMakeSticker,
                )
            }
            HingeAwareBottomBar {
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

private fun Modifier.clearOnEscape(picks: MultiSelectState): Modifier =
    onPreviewKeyEvent { event ->
        val clears = picks.hasSelection && event.key == Key.Escape && event.type == KeyEventType.KeyDown
        if (clears) picks.clear()
        clears
    }
