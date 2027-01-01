@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.recovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.headingText
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.launch
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_custody_backup_copied
import logdate.client.feature.core.generated.resources.account_custody_backup_copy
import logdate.client.feature.core.generated.resources.account_custody_backup_done
import logdate.client.feature.core.generated.resources.account_custody_backup_ready_body
import logdate.client.feature.core.generated.resources.account_custody_backup_ready_title
import logdate.client.feature.core.generated.resources.account_custody_passphrase_label
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun PassphraseActionDialog(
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
                modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                shapes = ButtonDefaults.shapes(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(UiRes.string.common_cancel)) }
        },
    )
}

@Composable
internal fun ExportedBackupDialog(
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
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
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
                modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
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
                modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(Res.string.account_custody_backup_done)) }
        },
    )
}
