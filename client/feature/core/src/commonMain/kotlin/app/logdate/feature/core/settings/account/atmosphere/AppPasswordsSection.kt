@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.client.repository.account.AppPasswordSummary
import app.logdate.feature.core.settings.ui.dialogs.DangerConfirmationDialog
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.launch
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.app_password_once_copied
import logdate.client.feature.core.generated.resources.app_password_once_copy
import logdate.client.feature.core.generated.resources.app_password_once_done
import logdate.client.feature.core.generated.resources.app_password_once_name_label
import logdate.client.feature.core.generated.resources.app_password_once_title
import logdate.client.feature.core.generated.resources.app_password_once_warning
import logdate.client.feature.core.generated.resources.app_passwords_create_action
import logdate.client.feature.core.generated.resources.app_passwords_create_confirm
import logdate.client.feature.core.generated.resources.app_passwords_create_description
import logdate.client.feature.core.generated.resources.app_passwords_create_dialog_body
import logdate.client.feature.core.generated.resources.app_passwords_create_dialog_title
import logdate.client.feature.core.generated.resources.app_passwords_created_date
import logdate.client.feature.core.generated.resources.app_passwords_name_label
import logdate.client.feature.core.generated.resources.app_passwords_name_placeholder
import logdate.client.feature.core.generated.resources.app_passwords_name_required
import logdate.client.feature.core.generated.resources.app_passwords_revoke_a11y
import logdate.client.feature.core.generated.resources.app_passwords_revoke_action
import logdate.client.feature.core.generated.resources.app_passwords_revoke_dialog_body
import logdate.client.feature.core.generated.resources.app_passwords_revoke_dialog_title
import logdate.client.feature.core.generated.resources.app_passwords_section_note
import logdate.client.feature.core.generated.resources.app_passwords_section_title
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * App passwords section displayed inside `SignInMethodsScreen` below Passkeys and linked providers.
 * Only rendered when the account's public identity is active and the server supports app passwords.
 */
@Composable
fun AppPasswordsSection(
    passwords: List<AppPasswordSummary>,
    activeAction: AtmosphereAction,
    onCreateAppPassword: (name: String) -> Unit,
    onRevokeAppPassword: (AppPasswordSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingRevoke by remember { mutableStateOf<AppPasswordSummary?>(null) }

    SettingsSection(
        title = stringResource(Res.string.app_passwords_section_title),
        description = stringResource(Res.string.app_passwords_section_note),
        modifier = modifier,
    ) {
        passwords.forEach { summary ->
            val revokeA11y = stringResource(Res.string.app_passwords_revoke_a11y, summary.name)
            val isRevoking = activeAction == AtmosphereAction.RevokingAppPassword(summary.id)
            SettingsRow(
                leadingContent = { Icon(Icons.Rounded.Password, contentDescription = null) },
                headlineContent = { Text(summary.name) },
                supportingContent = {
                    Text(stringResource(Res.string.app_passwords_created_date, formatReadableDate(summary.createdAt)))
                },
                trailingContent = {
                    ContentSwap(
                        targetState = isRevoking,
                        contentAlignment = Alignment.Center,
                        label = "revoke_password_trailing",
                    ) { revoking ->
                        if (revoking) {
                            LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize).loadingDescription())
                        } else {
                            IconButton(
                                onClick = { pendingRevoke = summary },
                                enabled = activeAction == AtmosphereAction.Idle,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = revokeA11y)
                            }
                        }
                    }
                },
            )
        }
        val isCreating = activeAction == AtmosphereAction.CreatingAppPassword
        SimpleSettingsItem(
            title = stringResource(Res.string.app_passwords_create_action),
            description = stringResource(Res.string.app_passwords_create_description),
            leadingContent = {
                ContentSwap(targetState = isCreating, contentAlignment = Alignment.Center, label = "create_password_icon") { creating ->
                    if (creating) {
                        LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize).loadingDescription())
                    } else {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            onClick = { showCreateDialog = true },
            enabled = activeAction == AtmosphereAction.Idle,
            action = {},
        )
    }

    if (showCreateDialog) {
        CreateAppPasswordDialog(
            onCreate = { name ->
                showCreateDialog = false
                onCreateAppPassword(name)
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    val passwordToRevoke = pendingRevoke
    if (passwordToRevoke != null) {
        DangerConfirmationDialog(
            onDismissRequest = { pendingRevoke = null },
            onConfirmation = {
                pendingRevoke = null
                onRevokeAppPassword(passwordToRevoke)
            },
            title = stringResource(Res.string.app_passwords_revoke_dialog_title, passwordToRevoke.name),
            message = stringResource(Res.string.app_passwords_revoke_dialog_body),
            confirmButtonText = stringResource(Res.string.app_passwords_revoke_action),
            icon = Icons.Rounded.Delete,
        )
    }
}

/**
 * Standard Material 3 Expressive dialog showing a newly created app password exactly once.
 */
@Composable
fun AppPasswordCreatedDialog(
    oneTimePassword: OneTimeAppPassword,
    onDone: () -> Unit,
    initiallyCopied: Boolean = false,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(oneTimePassword.password, initiallyCopied) { mutableStateOf(initiallyCopied) }
    val codeSurfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest

    AlertDialog(
        onDismissRequest = onDone,
        icon = { Icon(Icons.Rounded.Password, contentDescription = null) },
        title = {
            Text(
                text = stringResource(Res.string.app_password_once_title),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().headingText(),
            )
        },
        text = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                Text(
                    text = stringResource(Res.string.app_password_once_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = stringResource(Res.string.app_password_once_name_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = oneTimePassword.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Surface(
                    color = codeSurfaceColor,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            text = oneTimePassword.password,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 0.75.sp,
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(SettingsDefaults.CardPadding),
                        )
                    }
                }
            }
        },
        confirmButton = {
            ContentSwap(targetState = copied, label = "app_password_done_emphasis") { hasCopied ->
                if (hasCopied) {
                    Button(
                        onClick = onDone,
                        modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.app_password_once_done))
                    }
                } else {
                    TextButton(
                        onClick = onDone,
                        modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.app_password_once_done))
                    }
                }
            }
        },
        dismissButton = {
            ContentSwap(targetState = copied, label = "app_password_copy_state") { hasCopied ->
                if (hasCopied) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(plainTextClipEntry(oneTimePassword.password, sensitive = true))
                            }
                        },
                        modifier = Modifier.widthIn(min = 124.dp).heightIn(min = SettingsDefaults.MinimumTouchTarget),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Text(
                            text = stringResource(Res.string.app_password_once_copied),
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(plainTextClipEntry(oneTimePassword.password, sensitive = true))
                                copied = true
                            }
                        },
                        modifier = Modifier.widthIn(min = 124.dp).heightIn(min = SettingsDefaults.MinimumTouchTarget),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Text(
                            text = stringResource(Res.string.app_password_once_copy),
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun CreateAppPasswordDialog(
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(Res.string.app_passwords_create_dialog_title),
                modifier = Modifier.headingText(),
            )
        },
        text = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(Res.string.app_passwords_create_dialog_body))
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(64)
                        showError = false
                    },
                    label = { Text(stringResource(Res.string.app_passwords_name_label)) },
                    placeholder = { Text(stringResource(Res.string.app_passwords_name_placeholder)) },
                    singleLine = true,
                    isError = showError,
                    supportingText =
                        if (showError) {
                            { Text(stringResource(Res.string.app_passwords_name_required)) }
                        } else {
                            null
                        },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        showError = true
                    } else {
                        onCreate(trimmed)
                    }
                },
                modifier = Modifier.heightIn(min = SettingsDefaults.MinimumTouchTarget),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(Res.string.app_passwords_create_confirm))
            }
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
