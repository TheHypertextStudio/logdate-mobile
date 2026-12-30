@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.logdate.client.sync.space.migration.JournalDataKind
import app.logdate.client.sync.space.migration.JournalMoveProblem
import app.logdate.client.sync.space.migration.JournalMoveState
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.journal_data_drafts
import logdate.client.feature.core.generated.resources.journal_data_entries
import logdate.client.feature.core.generated.resources.journal_data_journals
import logdate.client.feature.core.generated.resources.journal_data_location_history
import logdate.client.feature.core.generated.resources.journal_data_media
import logdate.client.feature.core.generated.resources.journal_data_memberships
import logdate.client.feature.core.generated.resources.journal_data_moments
import logdate.client.feature.core.generated.resources.journal_storage_checking
import logdate.client.feature.core.generated.resources.journal_storage_enter_recovery_phrase
import logdate.client.feature.core.generated.resources.journal_storage_paused
import logdate.client.feature.core.generated.resources.journal_storage_paused_title
import logdate.client.feature.core.generated.resources.journal_storage_previous
import logdate.client.feature.core.generated.resources.journal_storage_previous_title
import logdate.client.feature.core.generated.resources.journal_storage_problem_another_device
import logdate.client.feature.core.generated.resources.journal_storage_problem_copy_differs
import logdate.client.feature.core.generated.resources.journal_storage_problem_identity_key
import logdate.client.feature.core.generated.resources.journal_storage_problem_media_unavailable
import logdate.client.feature.core.generated.resources.journal_storage_problem_missing_here
import logdate.client.feature.core.generated.resources.journal_storage_problem_not_on_server
import logdate.client.feature.core.generated.resources.journal_storage_problem_not_synced_here
import logdate.client.feature.core.generated.resources.journal_storage_problem_offline
import logdate.client.feature.core.generated.resources.journal_storage_problem_refused
import logdate.client.feature.core.generated.resources.journal_storage_problem_storage_full
import logdate.client.feature.core.generated.resources.journal_storage_problem_window_closed
import logdate.client.feature.core.generated.resources.journal_storage_sealed
import logdate.client.feature.core.generated.resources.journal_storage_sealed_title
import logdate.client.feature.core.generated.resources.journal_storage_switch_back
import logdate.client.feature.core.generated.resources.journal_storage_switch_back_dialog_message
import logdate.client.feature.core.generated.resources.journal_storage_switch_back_dialog_title
import logdate.client.feature.core.generated.resources.journal_storage_switch_back_row
import logdate.client.feature.core.generated.resources.journal_storage_switch_back_row_title
import logdate.client.feature.core.generated.resources.journal_storage_switching_back
import logdate.client.feature.core.generated.resources.journal_storage_switching_back_title
import logdate.client.feature.core.generated.resources.journal_storage_title
import logdate.client.feature.core.generated.resources.journal_storage_upgrade_title
import logdate.client.feature.core.generated.resources.journal_storage_upgrading_title
import logdate.client.feature.core.generated.resources.journal_storage_uploading
import logdate.client.feature.core.generated.resources.journal_storage_waiting
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant
import logdate.client.ui.generated.resources.Res as UiRes

object JournalStorageTags {
    const val SECTION = "journal-storage"
}

/**
 * Where the upgrade of the account's journal to sealed storage stands on this device, with what the
 * person can do about it: try a paused upgrade again, enter the recovery phrase it needs, or switch
 * back while the previous copy is kept. Each action is its own row under the status, so a long
 * explanation keeps the full width. Nothing is shown when the upgrade isn't offered.
 */
@Composable
fun JournalStorageSection(
    state: JournalMoveState,
    onTryAgain: () -> Unit,
    onSwitchBack: () -> Unit,
    onEnterRecoveryPhrase: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == JournalMoveState.NotOffered) return
    var confirmingSwitchBack by remember { mutableStateOf(false) }
    if (confirmingSwitchBack) {
        SwitchBackDialog(
            onConfirm = {
                confirmingSwitchBack = false
                onSwitchBack()
            },
            onDismiss = { confirmingSwitchBack = false },
        )
    }
    Column(
        modifier = modifier.fillMaxWidth().testTag(JournalStorageTags.SECTION),
        verticalArrangement = PresenceArrangement.spacedBy(SettingsDefaults.SectionHeaderGap),
    ) {
        Text(
            text = stringResource(Res.string.journal_storage_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.headingText().padding(horizontal = Spacing.xs),
        )
        SettingsSummaryCard {
            ContentSwap(targetState = state, contentKey = { it::class }) { shownState ->
                when (shownState) {
                    JournalMoveState.NotOffered -> {}

                    JournalMoveState.WaitingForSync -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.Schedule,
                            title = stringResource(Res.string.journal_storage_upgrade_title),
                            text = stringResource(Res.string.journal_storage_waiting),
                        )
                    }

                    is JournalMoveState.Uploading -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.CloudSync,
                            title = stringResource(Res.string.journal_storage_upgrading_title),
                            text = stringResource(Res.string.journal_storage_uploading, shownState.done, shownState.total),
                        )
                    }

                    JournalMoveState.Checking -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.CloudSync,
                            title = stringResource(Res.string.journal_storage_upgrading_title),
                            text = stringResource(Res.string.journal_storage_checking),
                        )
                    }

                    is JournalMoveState.Moved -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.CheckCircle,
                            title = stringResource(Res.string.journal_storage_sealed_title),
                            text = stringResource(Res.string.journal_storage_sealed),
                        )
                    }

                    JournalMoveState.SwitchingBack -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.History,
                            title = stringResource(Res.string.journal_storage_switching_back_title),
                            text = stringResource(Res.string.journal_storage_switching_back),
                        )
                    }

                    JournalMoveState.SwitchedBack -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.History,
                            title = stringResource(Res.string.journal_storage_previous_title),
                            text = stringResource(Res.string.journal_storage_previous),
                        )
                    }

                    is JournalMoveState.Stopped -> {
                        SettingsFactRow(
                            icon = Icons.Rounded.PauseCircle,
                            title = stringResource(Res.string.journal_storage_paused_title),
                            text = stringResource(Res.string.journal_storage_paused, problemText(shownState.problem)),
                        )
                    }
                }
            }
        }
        val keptUntil = (state as? JournalMoveState.Moved)?.previousCopyKeptUntil
        val stoppedProblem = (state as? JournalMoveState.Stopped)?.problem
        Presence(visible = keptUntil != null || stoppedProblem != null) {
            MaterialContainer {
                Presence(value = keptUntil) { until ->
                    SimpleSettingsItem(
                        title = stringResource(Res.string.journal_storage_switch_back_row_title),
                        description = stringResource(Res.string.journal_storage_switch_back_row, until.localDate()),
                        onClick = { confirmingSwitchBack = true },
                        action = {},
                    )
                }
                Presence(value = stoppedProblem) { problem ->
                    ContentSwap(targetState = problem == JournalMoveProblem.IdentityKeyMissing) { needsRecoveryPhrase ->
                        if (needsRecoveryPhrase) {
                            SimpleSettingsItem(
                                title = stringResource(Res.string.journal_storage_enter_recovery_phrase),
                                description = null,
                                onClick = onEnterRecoveryPhrase,
                                action = {},
                            )
                        } else {
                            SimpleSettingsItem(
                                title = stringResource(UiRes.string.common_try_again),
                                description = null,
                                onClick = onTryAgain,
                                action = {},
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchBackDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.journal_storage_switch_back_dialog_title), modifier = Modifier.headingText()) },
        text = { Text(stringResource(Res.string.journal_storage_switch_back_dialog_message)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.journal_storage_switch_back)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(UiRes.string.common_cancel)) }
        },
    )
}

@Composable
private fun problemText(problem: JournalMoveProblem): String =
    when (problem) {
        is JournalMoveProblem.MissingOnThisDevice -> {
            pluralStringResource(Res.plurals.journal_storage_problem_missing_here, problem.count, problem.count, kindName(problem.kind))
        }

        is JournalMoveProblem.NotOnServer -> {
            pluralStringResource(Res.plurals.journal_storage_problem_not_on_server, problem.count, problem.count, kindName(problem.kind))
        }

        is JournalMoveProblem.CopyDiffers -> {
            pluralStringResource(Res.plurals.journal_storage_problem_copy_differs, problem.count, problem.count, kindName(problem.kind))
        }

        is JournalMoveProblem.MediaUnavailable -> {
            pluralStringResource(Res.plurals.journal_storage_problem_media_unavailable, problem.count, problem.count)
        }

        is JournalMoveProblem.NotSyncedHere -> {
            stringResource(Res.string.journal_storage_problem_not_synced_here, kindName(problem.kind))
        }

        JournalMoveProblem.AnotherDeviceMoving -> {
            stringResource(Res.string.journal_storage_problem_another_device)
        }

        JournalMoveProblem.StorageFull -> {
            stringResource(Res.string.journal_storage_problem_storage_full)
        }

        JournalMoveProblem.IdentityKeyMissing -> {
            stringResource(Res.string.journal_storage_problem_identity_key)
        }

        JournalMoveProblem.Offline -> {
            stringResource(Res.string.journal_storage_problem_offline)
        }

        is JournalMoveProblem.ServerRefused -> {
            stringResource(Res.string.journal_storage_problem_refused, problem.code)
        }

        JournalMoveProblem.SwitchBackWindowClosed -> {
            stringResource(Res.string.journal_storage_problem_window_closed)
        }
    }

@Composable
private fun kindName(kind: JournalDataKind): String = stringResource(kind.label())

private fun JournalDataKind.label(): StringResource =
    when (this) {
        JournalDataKind.ENTRIES -> Res.string.journal_data_entries
        JournalDataKind.JOURNALS -> Res.string.journal_data_journals
        JournalDataKind.MEMBERSHIPS -> Res.string.journal_data_memberships
        JournalDataKind.DRAFTS -> Res.string.journal_data_drafts
        JournalDataKind.MOMENTS -> Res.string.journal_data_moments
        JournalDataKind.LOCATION_HISTORY -> Res.string.journal_data_location_history
        JournalDataKind.MEDIA -> Res.string.journal_data_media
    }

private fun Instant.localDate(): String = formatDateLocalized(toLocalDateTime(TimeZone.currentSystemDefault()).date)
