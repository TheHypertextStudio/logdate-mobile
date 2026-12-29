@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.recovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.AccountHostedPlcOperation
import app.logdate.client.repository.account.IdentityRecoveryFailure
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.launch
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_custody_backup_copied
import logdate.client.feature.core.generated.resources.account_custody_backup_copy
import logdate.client.feature.core.generated.resources.account_custody_backup_done
import logdate.client.feature.core.generated.resources.account_custody_backup_ready_body
import logdate.client.feature.core.generated.resources.account_custody_backup_ready_title
import logdate.client.feature.core.generated.resources.account_custody_export_busy
import logdate.client.feature.core.generated.resources.account_custody_export_confirm
import logdate.client.feature.core.generated.resources.account_custody_export_description
import logdate.client.feature.core.generated.resources.account_custody_export_dialog_body
import logdate.client.feature.core.generated.resources.account_custody_export_dialog_title
import logdate.client.feature.core.generated.resources.account_custody_export_title
import logdate.client.feature.core.generated.resources.account_custody_feedback_dismiss
import logdate.client.feature.core.generated.resources.account_custody_feedback_export_failed
import logdate.client.feature.core.generated.resources.account_custody_feedback_exported
import logdate.client.feature.core.generated.resources.account_custody_feedback_history_failed
import logdate.client.feature.core.generated.resources.account_custody_feedback_phrase_missing
import logdate.client.feature.core.generated.resources.account_custody_feedback_recover_failed
import logdate.client.feature.core.generated.resources.account_custody_feedback_recovered
import logdate.client.feature.core.generated.resources.account_custody_feedback_rotate_failed
import logdate.client.feature.core.generated.resources.account_custody_feedback_rotated
import logdate.client.feature.core.generated.resources.account_custody_history_description
import logdate.client.feature.core.generated.resources.account_custody_history_empty
import logdate.client.feature.core.generated.resources.account_custody_history_event_created
import logdate.client.feature.core.generated.resources.account_custody_history_event_deactivated
import logdate.client.feature.core.generated.resources.account_custody_history_event_other
import logdate.client.feature.core.generated.resources.account_custody_history_event_updated
import logdate.client.feature.core.generated.resources.account_custody_history_failed
import logdate.client.feature.core.generated.resources.account_custody_history_loading
import logdate.client.feature.core.generated.resources.account_custody_history_retry
import logdate.client.feature.core.generated.resources.account_custody_history_title
import logdate.client.feature.core.generated.resources.account_custody_passphrase_label
import logdate.client.feature.core.generated.resources.account_custody_passphrase_required
import logdate.client.feature.core.generated.resources.account_custody_recover_busy
import logdate.client.feature.core.generated.resources.account_custody_recover_confirm
import logdate.client.feature.core.generated.resources.account_custody_recover_description
import logdate.client.feature.core.generated.resources.account_custody_recover_dialog_body
import logdate.client.feature.core.generated.resources.account_custody_recover_dialog_title
import logdate.client.feature.core.generated.resources.account_custody_recover_title
import logdate.client.feature.core.generated.resources.account_custody_rotate_busy
import logdate.client.feature.core.generated.resources.account_custody_rotate_confirm
import logdate.client.feature.core.generated.resources.account_custody_rotate_description
import logdate.client.feature.core.generated.resources.account_custody_rotate_dialog_body
import logdate.client.feature.core.generated.resources.account_custody_rotate_dialog_title
import logdate.client.feature.core.generated.resources.account_custody_rotate_title
import logdate.client.feature.core.generated.resources.account_custody_section_title
import logdate.client.feature.core.generated.resources.account_recovery_error_device
import logdate.client.feature.core.generated.resources.account_recovery_error_other
import logdate.client.feature.core.generated.resources.account_recovery_error_passkey_required
import logdate.client.feature.core.generated.resources.account_recovery_error_signed_out
import logdate.client.feature.core.generated.resources.account_recovery_error_step_up_failed
import logdate.client.feature.core.generated.resources.account_recovery_error_step_up_unavailable
import logdate.client.feature.core.generated.resources.account_recovery_error_unreachable
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

private enum class CustodyDialog {
    EXPORT,
    ROTATE,
    RECOVER,
}

/**
 * Plain-language account key custody controls shown only when the connected server advertises
 * recovery-key or identity-publishing protocol features.
 */
@Composable
fun IdentityCustodySection(
    state: IdentityCustodyUiState,
    actions: IdentityCustodyActions,
    modifier: Modifier = Modifier,
) {
    var openDialog by remember { mutableStateOf<CustodyDialog?>(null) }

    Presence(
        value = state as? IdentityCustodyUiState.Available,
        modifier = modifier,
    ) { available ->
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
            SettingsSection(title = stringResource(Res.string.account_custody_section_title)) {
                Presence(visible = available.capabilities.canExportKey) {
                    SimpleSettingsItem(
                        title = stringResource(Res.string.account_custody_export_title),
                        description =
                            stringResource(
                                if (available.activeAction == IdentityCustodyAction.EXPORTING) {
                                    Res.string.account_custody_export_busy
                                } else {
                                    Res.string.account_custody_export_description
                                },
                            ),
                        leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null) },
                        onClick = { openDialog = CustodyDialog.EXPORT },
                        enabled = !available.isBusy,
                        action = {
                            Presence(visible = available.activeAction == IdentityCustodyAction.EXPORTING, axis = PresenceAxis.None) {
                                LoadingIndicator(modifier = Modifier.size(24.dp).loadingDescription())
                            }
                        },
                    )
                }

                Presence(visible = available.capabilities.canRotateKey) {
                    SimpleSettingsItem(
                        title = stringResource(Res.string.account_custody_rotate_title),
                        description =
                            stringResource(
                                if (available.activeAction == IdentityCustodyAction.ROTATING) {
                                    Res.string.account_custody_rotate_busy
                                } else {
                                    Res.string.account_custody_rotate_description
                                },
                            ),
                        leadingContent = { Icon(Icons.Outlined.Autorenew, contentDescription = null) },
                        onClick = { openDialog = CustodyDialog.ROTATE },
                        enabled = !available.isBusy,
                        action = {
                            Presence(visible = available.activeAction == IdentityCustodyAction.ROTATING, axis = PresenceAxis.None) {
                                LoadingIndicator(modifier = Modifier.size(24.dp).loadingDescription())
                            }
                        },
                    )
                }

                Presence(visible = available.capabilities.canRecoverAccountKey) {
                    SimpleSettingsItem(
                        title = stringResource(Res.string.account_custody_recover_title),
                        description =
                            stringResource(
                                if (available.activeAction == IdentityCustodyAction.RECOVERING) {
                                    Res.string.account_custody_recover_busy
                                } else {
                                    Res.string.account_custody_recover_description
                                },
                            ),
                        leadingContent = { Icon(Icons.Outlined.Key, contentDescription = null) },
                        onClick = { openDialog = CustodyDialog.RECOVER },
                        enabled = !available.isBusy,
                        action = {
                            Presence(visible = available.activeAction == IdentityCustodyAction.RECOVERING, axis = PresenceAxis.None) {
                                LoadingIndicator(modifier = Modifier.size(24.dp).loadingDescription())
                            }
                        },
                    )
                }

                Presence(visible = available.capabilities.canViewChangeHistory) {
                    SimpleSettingsItem(
                        title = stringResource(Res.string.account_custody_history_title),
                        description =
                            stringResource(
                                if (available.activeAction == IdentityCustodyAction.LOADING_HISTORY) {
                                    Res.string.account_custody_history_loading
                                } else {
                                    Res.string.account_custody_history_description
                                },
                            ),
                        leadingContent = { Icon(Icons.Outlined.History, contentDescription = null) },
                        onClick = actions.onLoadChangeHistory,
                        enabled = !available.isBusy,
                        action = {
                            Presence(visible = available.activeAction == IdentityCustodyAction.LOADING_HISTORY, axis = PresenceAxis.None) {
                                LoadingIndicator(modifier = Modifier.size(24.dp).loadingDescription())
                            }
                        },
                    )
                }
            }

            Presence(value = available.feedback) { feedback ->
                CustodyFeedbackRow(feedback = feedback, onDismiss = actions.onDismissFeedback)
            }

            Presence(value = available.history.takeUnless { it == IdentityChangeHistoryState.NotLoaded }) { history ->
                ChangeHistoryPanel(history = history, onRetry = actions.onLoadChangeHistory)
            }
        }
    }

    val available = state as? IdentityCustodyUiState.Available
    when (openDialog) {
        CustodyDialog.EXPORT -> {
            PassphraseActionDialog(
                title = stringResource(Res.string.account_custody_export_dialog_title),
                body = stringResource(Res.string.account_custody_export_dialog_body),
                confirmLabel = stringResource(Res.string.account_custody_export_confirm),
                onConfirm = { passphrase ->
                    openDialog = null
                    actions.onExportKeyBackup(passphrase)
                },
                onDismiss = { openDialog = null },
            )
        }

        CustodyDialog.ROTATE -> {
            PassphraseActionDialog(
                title = stringResource(Res.string.account_custody_rotate_dialog_title),
                body = stringResource(Res.string.account_custody_rotate_dialog_body),
                confirmLabel = stringResource(Res.string.account_custody_rotate_confirm),
                onConfirm = { passphrase ->
                    openDialog = null
                    actions.onRotateKey(passphrase)
                },
                onDismiss = { openDialog = null },
            )
        }

        CustodyDialog.RECOVER -> {
            AlertDialog(
                onDismissRequest = { openDialog = null },
                title = {
                    Text(
                        stringResource(Res.string.account_custody_recover_dialog_title),
                        modifier = Modifier.headingText(),
                    )
                },
                text = { Text(stringResource(Res.string.account_custody_recover_dialog_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            openDialog = null
                            actions.onRecoverAccountKey()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(Res.string.account_custody_recover_confirm)) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { openDialog = null },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(UiRes.string.common_cancel)) }
                },
            )
        }

        null -> {}
    }

    val exportedBackup = available?.exportedKeyJson
    if (exportedBackup != null) {
        ExportedBackupDialog(
            encodedBackup = exportedBackup,
            onDismiss = actions.onClearExportedKey,
        )
    }
}

@Composable
private fun CustodyFeedbackRow(
    feedback: IdentityCustodyFeedback,
    onDismiss: () -> Unit,
) {
    val isError =
        feedback is IdentityCustodyFeedback.OperationFailed ||
            feedback is IdentityCustodyFeedback.RecoveryFailed ||
            feedback == IdentityCustodyFeedback.PhraseMissing ||
            feedback == IdentityCustodyFeedback.PassphraseRequired
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = feedbackMessage(feedback),
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.account_custody_feedback_dismiss)) }
        }
    }
}

@Composable
private fun ChangeHistoryPanel(
    history: IdentityChangeHistoryState,
    onRetry: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        ContentSwap(
            targetState = history,
            contentKey = { it::class },
            label = "account_custody_history",
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
        ) { shown ->
            when (shown) {
                IdentityChangeHistoryState.NotLoaded -> {}

                IdentityChangeHistoryState.Loading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadingIndicator(modifier = Modifier.size(20.dp).loadingDescription())
                        Text(
                            text = stringResource(Res.string.account_custody_history_loading),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                IdentityChangeHistoryState.Failed -> {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(
                            text = stringResource(Res.string.account_custody_history_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.heightIn(min = 48.dp),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(stringResource(Res.string.account_custody_history_retry)) }
                    }
                }

                is IdentityChangeHistoryState.Loaded -> {
                    ContentSwap(
                        targetState = shown.entries.isEmpty(),
                        label = "account_custody_history_entries",
                    ) { empty ->
                        if (empty) {
                            Text(
                                text = stringResource(Res.string.account_custody_history_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                shown.entries.forEach { entry -> ChangeHistoryRow(entry) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeHistoryRow(entry: AccountHostedPlcOperation) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = historyEventLabel(entry.operationType),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = entry.createdAt.substringBefore("T"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PassphraseActionDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val passphraseState = rememberTextFieldState()
    val passphrase = passphraseState.text.toString()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, modifier = Modifier.headingText()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                OutlinedSecureTextField(
                    state = passphraseState,
                    label = { Text(stringResource(Res.string.account_custody_passphrase_label)) },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(passphrase) },
                enabled = passphrase.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(UiRes.string.common_cancel)) }
        },
    )
}

@Composable
private fun ExportedBackupDialog(
    encodedBackup: String,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(encodedBackup) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(Res.string.account_custody_backup_ready_title),
                modifier = Modifier.headingText(),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    stringResource(Res.string.account_custody_backup_ready_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                ) {
                    Text(
                        text = encodedBackup,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(Spacing.sm),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(plainTextClipEntry(encodedBackup, sensitive = true))
                        copied = true
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text =
                        stringResource(
                            if (copied) Res.string.account_custody_backup_copied else Res.string.account_custody_backup_copy,
                        ),
                    modifier = Modifier.padding(start = Spacing.xs),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.account_custody_backup_done)) }
        },
    )
}

@Composable
private fun feedbackMessage(feedback: IdentityCustodyFeedback): String =
    when (feedback) {
        IdentityCustodyFeedback.KeyExported -> {
            stringResource(Res.string.account_custody_feedback_exported)
        }

        IdentityCustodyFeedback.KeyRotated -> {
            stringResource(Res.string.account_custody_feedback_rotated)
        }

        IdentityCustodyFeedback.KeyRecovered -> {
            stringResource(Res.string.account_custody_feedback_recovered)
        }

        IdentityCustodyFeedback.PhraseMissing -> {
            stringResource(Res.string.account_custody_feedback_phrase_missing)
        }

        IdentityCustodyFeedback.PassphraseRequired -> {
            stringResource(Res.string.account_custody_passphrase_required)
        }

        is IdentityCustodyFeedback.RecoveryFailed -> {
            stringResource(
                when (feedback.failure) {
                    IdentityRecoveryFailure.STEP_UP_FAILED -> Res.string.account_recovery_error_step_up_failed
                    IdentityRecoveryFailure.STEP_UP_UNAVAILABLE -> Res.string.account_recovery_error_step_up_unavailable
                    IdentityRecoveryFailure.PASSKEY_REQUIRED -> Res.string.account_recovery_error_passkey_required
                    IdentityRecoveryFailure.SIGNED_OUT -> Res.string.account_recovery_error_signed_out
                    IdentityRecoveryFailure.UNREACHABLE -> Res.string.account_recovery_error_unreachable
                    IdentityRecoveryFailure.DEVICE_ERROR -> Res.string.account_recovery_error_device
                    else -> Res.string.account_recovery_error_other
                },
            )
        }

        is IdentityCustodyFeedback.OperationFailed -> {
            stringResource(
                when (feedback.operation) {
                    CustodyOperationKind.EXPORT -> Res.string.account_custody_feedback_export_failed
                    CustodyOperationKind.ROTATE -> Res.string.account_custody_feedback_rotate_failed
                    CustodyOperationKind.RECOVER -> Res.string.account_custody_feedback_recover_failed
                    CustodyOperationKind.HISTORY -> Res.string.account_custody_feedback_history_failed
                },
            )
        }
    }

@Composable
private fun historyEventLabel(operationType: String): String =
    stringResource(
        when (operationType.lowercase()) {
            "create" -> Res.string.account_custody_history_event_created
            "plc_operation", "operation" -> Res.string.account_custody_history_event_updated
            "plc_tombstone", "tombstone" -> Res.string.account_custody_history_event_deactivated
            else -> Res.string.account_custody_history_event_other
        },
    )
