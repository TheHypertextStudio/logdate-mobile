@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.delete

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_delete_title
import logdate.client.feature.core.generated.resources.delete_account_action
import logdate.client.feature.core.generated.resources.delete_account_confirm_message
import logdate.client.feature.core.generated.resources.delete_account_confirm_message_erase
import logdate.client.feature.core.generated.resources.delete_account_confirm_title
import logdate.client.feature.core.generated.resources.delete_account_done_body
import logdate.client.feature.core.generated.resources.delete_account_done_title
import logdate.client.feature.core.generated.resources.delete_account_erase_device
import logdate.client.feature.core.generated.resources.delete_account_erase_device_description
import logdate.client.feature.core.generated.resources.delete_account_failed_offline
import logdate.client.feature.core.generated.resources.delete_account_failed_server
import logdate.client.feature.core.generated.resources.delete_account_failed_signed_out
import logdate.client.feature.core.generated.resources.delete_account_failed_unavailable
import logdate.client.feature.core.generated.resources.delete_account_what_account
import logdate.client.feature.core.generated.resources.delete_account_what_passkeys
import logdate.client.feature.core.generated.resources.delete_account_what_permanent
import logdate.client.feature.core.generated.resources.delete_account_what_synced
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Deletes the account after spelling out what goes and what stays.
 *
 * @param onDeviceErased called once the account is deleted and this device erased, so the app can
 *   return to its first-run state
 */
@Composable
fun DeleteAccountScreen(
    onBack: () -> Unit,
    onDeviceErased: () -> Unit,
    viewModel: DeleteAccountViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.phase) {
        val phase = state.phase
        if (phase is DeleteAccountUiState.Phase.Deleted && phase.erasedThisDevice) onDeviceErased()
    }

    DeleteAccountContent(
        state = state,
        onBack = onBack,
        onEraseThisDeviceChange = viewModel::setEraseThisDevice,
        onDelete = viewModel::delete,
    )
}

@Composable
fun DeleteAccountContent(
    state: DeleteAccountUiState,
    onBack: () -> Unit,
    onEraseThisDeviceChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }

    SettingsScaffold(title = stringResource(Res.string.account_delete_title), onBack = onBack) {
        item {
            ContentSwap(
                targetState = state,
                contentKey = { it.phase is DeleteAccountUiState.Phase.Deleted },
                label = "delete_account_phase",
            ) { shown ->
                val phase = shown.phase
                if (phase is DeleteAccountUiState.Phase.Deleted) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        Text(
                            stringResource(Res.string.delete_account_done_title),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.headingText(),
                        )
                        Text(
                            stringResource(Res.string.delete_account_done_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = onBack, shapes = ButtonDefaults.shapes()) { Text(stringResource(UiRes.string.common_done)) }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
                    ) {
                        SettingsSummaryCard {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                SettingsFactRow(
                                    Icons.Rounded.PersonOff,
                                    stringResource(Res.string.delete_account_what_account, shown.serverName),
                                )
                                SettingsFactRow(Icons.Rounded.CloudOff, stringResource(Res.string.delete_account_what_synced))
                                SettingsFactRow(Icons.Rounded.Key, stringResource(Res.string.delete_account_what_passkeys))
                                SettingsFactRow(Icons.Rounded.WarningAmber, stringResource(Res.string.delete_account_what_permanent))
                            }
                        }
                        MaterialContainer {
                            SettingsRow(
                                leadingContent = { Checkbox(checked = shown.eraseThisDevice, onCheckedChange = null) },
                                headlineContent = { Text(stringResource(Res.string.delete_account_erase_device)) },
                                supportingContent = { Text(stringResource(Res.string.delete_account_erase_device_description)) },
                                modifier =
                                    Modifier.toggleable(
                                        value = shown.eraseThisDevice,
                                        enabled = phase != DeleteAccountUiState.Phase.Deleting,
                                        role = Role.Checkbox,
                                        onValueChange = onEraseThisDeviceChange,
                                    ),
                            )
                        }
                        Presence(value = phase as? DeleteAccountUiState.Phase.Failed) { failed ->
                            Text(
                                text = failureMessage(failed.reason, shown.serverName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            onClick = { confirming = true },
                            enabled = phase != DeleteAccountUiState.Phase.Deleting,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            ContentSwap(
                                targetState = phase == DeleteAccountUiState.Phase.Deleting,
                                contentAlignment = Alignment.Center,
                                label = "delete_account_button",
                            ) { deleting ->
                                if (deleting) {
                                    LoadingIndicator(
                                        modifier = Modifier.size(SettingsDefaults.IconSize),
                                        color = MaterialTheme.colorScheme.onError,
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                                        Text(
                                            stringResource(Res.string.delete_account_action),
                                            modifier = Modifier.padding(start = Spacing.sm),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(Res.string.delete_account_confirm_title), modifier = Modifier.headingText()) },
            text = {
                val message =
                    if (state.eraseThisDevice) {
                        Res.string.delete_account_confirm_message_erase
                    } else {
                        Res.string.delete_account_confirm_message
                    }
                Text(stringResource(message, state.serverName))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onDelete()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.delete_account_action), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirming = false },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(UiRes.string.common_cancel)) }
            },
        )
    }
}

@Composable
private fun failureMessage(
    reason: DeleteAccountFailure,
    serverName: String,
): String =
    when (reason) {
        DeleteAccountFailure.OFFLINE -> stringResource(Res.string.delete_account_failed_offline, serverName)
        DeleteAccountFailure.UNAVAILABLE -> stringResource(Res.string.delete_account_failed_unavailable, serverName)
        DeleteAccountFailure.NOT_SIGNED_IN -> stringResource(Res.string.delete_account_failed_signed_out)
        DeleteAccountFailure.SERVER -> stringResource(Res.string.delete_account_failed_server, serverName)
    }

@Preview
@Composable
private fun DeleteAccountPreview() {
    DeleteAccountContent(
        state = DeleteAccountUiState(serverName = "LogDate Cloud"),
        onBack = {},
        onEraseThisDeviceChange = {},
        onDelete = {},
    )
}
