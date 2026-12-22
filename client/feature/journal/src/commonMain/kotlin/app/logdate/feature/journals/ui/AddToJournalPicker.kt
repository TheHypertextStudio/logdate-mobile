@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.journals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import app.logdate.shared.model.Journal
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.theme.Spacing
import logdate.client.feature.journal.generated.resources.Res
import logdate.client.feature.journal.generated.resources.add_to_journal
import logdate.client.feature.journal.generated.resources.create_new_journal
import logdate.client.feature.journal.generated.resources.no_journals_yet
import logdate.client.feature.journal.generated.resources.no_other_journals
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Adaptive picker for adding one or more notes to one or more journals.
 *
 * Renders as a bottom sheet on compact screens and a dialog on expanded screens. A whole row checks
 * or unchecks its journal. The caller owns the notes, loads the journals, and saves each change as
 * [onToggleMembership] reports it, so closing the picker only closes it.
 *
 * @param currentJournalId The journal the notes are being viewed in (excluded from the list).
 * @param journals All available journals.
 * @param memberJournalIds IDs of journals that already hold every one of the notes.
 * @param onToggleMembership Called when a journal is checked or unchecked.
 * @param onDismiss Called when the picker is dismissed.
 * @param onCreateJournal Offers to create a journal when there is none to choose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToJournalPicker(
    currentJournalId: Uuid? = null,
    journals: List<Journal>,
    memberJournalIds: Set<Uuid>,
    onToggleMembership: (journalId: Uuid, add: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onCreateJournal: (() -> Unit)? = null,
) {
    val isExpanded =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND)

    val filteredJournals =
        remember(journals, currentJournalId) {
            if (currentJournalId != null) {
                journals.filter { it.id != currentJournalId }
            } else {
                journals
            }
        }

    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (isExpanded) {
        AddToJournalDialog(
            journals = filteredJournals,
            memberJournalIds = memberJournalIds,
            onToggleMembership = onToggleMembership,
            onDismiss = onDismiss,
            onCreateJournal = onCreateJournal,
        )
    } else {
        AddToJournalSheet(
            journals = filteredJournals,
            memberJournalIds = memberJournalIds,
            onToggleMembership = onToggleMembership,
            onDismiss = onDismiss,
            onCreateJournal = onCreateJournal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToJournalSheet(
    journals: List<Journal>,
    memberJournalIds: Set<Uuid>,
    onToggleMembership: (journalId: Uuid, add: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onCreateJournal: (() -> Unit)?,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    PlatformSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Text(
            text = stringResource(Res.string.add_to_journal),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        )
        JournalPickerContent(
            journals = journals,
            memberJournalIds = memberJournalIds,
            onToggleMembership = onToggleMembership,
            onCreateJournal = onCreateJournal,
            modifier = Modifier.padding(bottom = Spacing.lg),
        )
    }
}

@Composable
private fun AddToJournalDialog(
    journals: List<Journal>,
    memberJournalIds: Set<Uuid>,
    onToggleMembership: (journalId: Uuid, add: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onCreateJournal: (() -> Unit)?,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.add_to_journal)) },
        text = {
            JournalPickerContent(
                journals = journals,
                memberJournalIds = memberJournalIds,
                onToggleMembership = onToggleMembership,
                onCreateJournal = onCreateJournal,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(UiRes.string.common_done))
            }
        },
    )
}

@Composable
private fun JournalPickerContent(
    journals: List<Journal>,
    memberJournalIds: Set<Uuid>,
    onToggleMembership: (journalId: Uuid, add: Boolean) -> Unit,
    onCreateJournal: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = journals,
        modifier = modifier,
        contentKey = { it.isEmpty() },
    ) { shownJournals ->
        if (shownJournals.isEmpty()) {
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    text = stringResource(if (onCreateJournal == null) Res.string.no_other_journals else Res.string.no_journals_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                @StaticBranch(StaticBranchReason.OptionalSlot)
                if (onCreateJournal != null) {
                    FilledTonalButton(onClick = onCreateJournal) { Text(stringResource(Res.string.create_new_journal)) }
                }
            }
        } else {
            LazyColumn {
                items(shownJournals, key = { it.id }) { journal ->
                    JournalPickerRow(
                        journal = journal,
                        checked = journal.id in memberJournalIds,
                        onCheckedChange = { checked -> onToggleMembership(journal.id, checked) },
                    )
                }
            }
        }
    }
}

/** One journal. The row is the control, so its name and its checkbox are read and tapped as one. */
@Composable
private fun JournalPickerRow(
    journal: Journal,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .heightIn(min = 56.dp)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        JournalCover(
            journal = journal,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = journal.title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}
