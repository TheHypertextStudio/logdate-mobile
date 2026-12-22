@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.pick

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.logdate.feature.journals.ui.AddToJournalPicker
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.ui.common.MultiSelectState
import app.logdate.ui.common.SelectionAction
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_pick_add_to_journal
import logdate.client.feature.library.generated.resources.library_pick_carousel
import logdate.client.feature.library.generated.resources.library_pick_postcard
import logdate.client.feature.library.generated.resources.library_pick_problem_journal
import logdate.client.feature.library.generated.resources.library_pick_problem_share
import logdate.client.feature.library.generated.resources.library_pick_problem_write
import logdate.client.feature.library.generated.resources.library_pick_saving
import logdate.client.feature.library.generated.resources.library_pick_share
import logdate.client.feature.library.generated.resources.library_pick_write
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/** The items still in the Library for [pickedIds], in the order they were picked. */
internal fun LibraryUiState.pickedItems(pickedIds: Set<String>): List<LibraryMediaItem> {
    if (this !is LibraryUiState.Content || pickedIds.isEmpty()) return emptyList()
    val picked = groups.flatMap { it.items }.filter { it.uid.toString() in pickedIds }.associateBy { it.uid.toString() }
    return pickedIds.mapNotNull(picked::get)
}

/**
 * What can be done with [picked], in the order the bar shows it. An action whose callback is null or
 * that this device can't do is left out, and so are Share and Write when [picked] holds something
 * without a file. Postcards and carousels need at least one photo and use only the photos and videos.
 */
@Composable
internal fun libraryPickActions(
    picked: List<LibraryMediaItem>,
    onShare: ((List<LibraryMediaItem>) -> Unit)?,
    onWrite: ((List<LibraryMediaItem>) -> Unit)?,
    onAddToJournal: ((List<LibraryMediaItem>) -> Unit)?,
    onMakePostcard: ((List<LibraryMediaItem>) -> Unit)? = null,
    onMakeCarousel: ((List<LibraryMediaItem>) -> Unit)? = null,
): List<SelectionAction> {
    val hasPhoto = picked.any { !it.isVideo && !it.isAudio && !it.isHandwriting }
    // Handwriting has no file to hand over yet, and leaving it out of a share without a word would mislead.
    val hasFiles = picked.none { it.isHandwriting }
    return listOfNotNull(
        onShare?.takeIf { hasFiles }?.let {
            SelectionAction(
                stringResource(Res.string.library_pick_share),
                PlatformIcons.share(),
            ) { it(picked) }
        },
        onWrite?.takeIf { hasFiles }?.let {
            SelectionAction(
                stringResource(Res.string.library_pick_write),
                PlatformIcons.edit(),
            ) { it(picked) }
        },
        onAddToJournal?.let {
            SelectionAction(stringResource(Res.string.library_pick_add_to_journal), PlatformIcons.journal()) { it(picked) }
        },
        onMakePostcard?.takeIf { hasPhoto }?.let {
            SelectionAction(stringResource(Res.string.library_pick_postcard), PlatformIcons.postcard()) { it(picked) }
        },
        onMakeCarousel?.takeIf { hasPhoto }?.let {
            SelectionAction(stringResource(Res.string.library_pick_carousel), PlatformIcons.carousel()) { it(picked) }
        },
    )
}

/** The id that leads to each item's stored photo: its entry when it has one, or the link to the phone's gallery. */
internal fun List<LibraryMediaItem>.photoIds(): List<Uuid> = filterNot { it.isHandwriting }.map { it.noteIds.firstOrNull() ?: it.uid }

@Composable
internal fun LibraryPickUiState.progressText(): String? = savingCount?.let { pluralStringResource(Res.plurals.library_pick_saving, it, it) }

@Composable
internal fun LibraryPickUiState.problemText(): String? =
    when (problem) {
        LibraryPickProblem.Share -> stringResource(Res.string.library_pick_problem_share)
        LibraryPickProblem.Write -> stringResource(Res.string.library_pick_problem_write)
        LibraryPickProblem.AddToJournal -> stringResource(Res.string.library_pick_problem_journal)
        null -> null
    }

/**
 * Carries out what the pick bar started: opens the new entry once its files are ready, and shows the
 * journal picker. Unpicks everything when either is done.
 */
@Composable
internal fun LibraryPickOutcomes(
    state: LibraryPickUiState,
    viewModel: LibraryPickViewModel,
    picks: MultiSelectState,
    onWriteAbout: ((List<String>) -> Unit)?,
    onCreateJournal: (() -> Unit)?,
) {
    LaunchedEffect(state.readyToWrite) {
        val files = state.readyToWrite ?: return@LaunchedEffect
        viewModel.onWriteOpened()
        picks.clear()
        onWriteAbout?.invoke(files)
    }
    state.journals?.let { journals ->
        AddToJournalPicker(
            journals = journals.journals,
            memberJournalIds = journals.containing,
            onToggleMembership = viewModel::setInJournal,
            onDismiss = { if (viewModel.closeJournals()) picks.clear() },
            onCreateJournal =
                onCreateJournal?.let { create ->
                    {
                        viewModel.closeJournals()
                        create()
                    }
                },
        )
    }
}
