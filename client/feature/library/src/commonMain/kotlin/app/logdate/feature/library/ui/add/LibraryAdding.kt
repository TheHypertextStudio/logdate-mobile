@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.client.domain.media.AddMediaOutcome
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.client.domain.media.AddMediaResult
import app.logdate.client.domain.media.AddedMedia
import app.logdate.client.media.MediaKind
import app.logdate.ui.common.DragContents
import app.logdate.ui.common.DroppedItems
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import app.logdate.util.formatMonthYearLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_add_and_problem
import logdate.client.feature.library.generated.resources.library_add_existing
import logdate.client.feature.library.generated.resources.library_add_show
import logdate.client.feature.library.generated.resources.library_add_try_again
import logdate.client.feature.library.generated.resources.library_add_undo
import logdate.client.feature.library.generated.resources.library_add_undo_failed
import logdate.client.feature.library.generated.resources.library_add_unreadable
import logdate.client.feature.library.generated.resources.library_add_unsupported
import logdate.client.feature.library.generated.resources.library_added_items
import logdate.client.feature.library.generated.resources.library_added_items_to
import logdate.client.feature.library.generated.resources.library_added_photos
import logdate.client.feature.library.generated.resources.library_added_photos_to
import logdate.client.feature.library.generated.resources.library_added_videos
import logdate.client.feature.library.generated.resources.library_added_videos_to
import logdate.client.feature.library.generated.resources.library_adding
import logdate.client.feature.library.generated.resources.library_drop_here
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/** Whether the Library takes a drag: files from another app. What LogDate drags is here already. */
internal fun DragContents.belongsInLibrary(): Boolean = hasFiles && !isFromLogDate

/** Adds the files in [dropped]. Answers whether there were any. */
internal fun LibraryAddViewModel.addDropped(dropped: DroppedItems): Boolean {
    val files = dropped.items.mapNotNull { it.uri }.filter { it.startsWith("content:") || it.startsWith("file:") }
    add(files, onFinished = dropped::release)
    return files.isNotEmpty()
}

/** Says what became of the files that were added, with Undo, or with Show for one that was here before. */
@Composable
internal fun LibraryAddOutcomes(
    outcome: AddMediaOutcome?,
    snackbar: SnackbarHostState,
    onUndo: (AddMediaResult) -> Unit,
    onShow: (Uuid) -> Unit,
    onShown: (AddMediaOutcome) -> Unit,
) {
    LaunchedEffect(outcome) {
        if (outcome == null) return@LaunchedEffect
        val (action, act) = outcome.action(onUndo, onShow)
        val answer = snackbar.showSnackbar(outcome.message(), action, duration = SnackbarDuration.Long)
        onShown(outcome)
        if (answer == SnackbarResult.ActionPerformed) act()
    }
}

private suspend fun AddMediaOutcome.action(
    onUndo: (AddMediaResult) -> Unit,
    onShow: (Uuid) -> Unit,
): Pair<String?, () -> Unit> =
    when (this) {
        is AddMediaOutcome.UndoFailed -> {
            getString(Res.string.library_add_try_again) to { onUndo(result) }
        }

        is AddMediaOutcome.Finished -> {
            val existing = result.existing.firstOrNull()
            when {
                result.added.isNotEmpty() -> getString(Res.string.library_add_undo) to { onUndo(result) }
                existing != null -> getString(Res.string.library_add_show) to { onShow(existing) }
                else -> null to {}
            }
        }
    }

private suspend fun AddMediaOutcome.message(): String =
    when (this) {
        is AddMediaOutcome.UndoFailed -> {
            getString(Res.string.library_add_undo_failed)
        }

        is AddMediaOutcome.Finished -> {
            // With a problem to report too, the month would be too much to read.
            val nameMonth = result.unreadable + result.unsupported == 0
            val done =
                when {
                    result.added.isNotEmpty() -> result.added.summary(nameMonth)
                    result.existing.isNotEmpty() -> getString(Res.string.library_add_existing)
                    else -> null
                }
            val problem =
                when {
                    result.unreadable > 0 -> getPluralString(Res.plurals.library_add_unreadable, result.unreadable, result.unreadable)
                    result.unsupported > 0 -> getPluralString(Res.plurals.library_add_unsupported, result.unsupported, result.unsupported)
                    else -> null
                }
            if (done != null && problem != null) getString(Res.string.library_add_and_problem, done, problem) else done ?: problem.orEmpty()
        }
    }

/** "3 photos saved to July 2026", or without the month when they were taken in different ones. */
private suspend fun List<AddedMedia>.summary(nameMonth: Boolean): String {
    val month =
        map {
            it.takenAt
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .date.yearMonth
        }.distinct().singleOrNull()?.takeIf { nameMonth }?.let(::formatMonthYearLocalized)
    val (plain, toMonth) =
        when (map { it.kind }.distinct().singleOrNull()) {
            MediaKind.Photo -> Res.plurals.library_added_photos to Res.plurals.library_added_photos_to
            MediaKind.Video -> Res.plurals.library_added_videos to Res.plurals.library_added_videos_to
            else -> Res.plurals.library_added_items to Res.plurals.library_added_items_to
        }
    return if (month == null) getPluralString(plain, size, size) else getPluralString(toMonth, size, size, month)
}

/** Says how far along copying is. The account button says the same after the Library is left. */
@Composable
internal fun LibraryAddProgressPill(
    progress: AddMediaProgress,
    modifier: Modifier = Modifier,
) {
    LibraryPill(modifier) {
        CircularProgressIndicator(Modifier.size(18.dp).clearAndSetSemantics {}, strokeWidth = 2.dp)
        Text(
            stringResource(Res.string.library_adding, progress.current, progress.total),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Says what letting go of a drag here does. */
@Composable
internal fun LibraryDropHint(modifier: Modifier = Modifier) {
    LibraryPill(modifier) {
        Text(stringResource(Res.string.library_drop_here), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LibraryPill(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.padding(Spacing.md).widthIn(max = 360.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised),
        shadowElevation = 3.dp,
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}
