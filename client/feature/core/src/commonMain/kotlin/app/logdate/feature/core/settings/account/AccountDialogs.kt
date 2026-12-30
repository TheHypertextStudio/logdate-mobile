@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_sign_out_action
import logdate.client.feature.core.generated.resources.account_sign_out_confirm_message
import logdate.client.feature.core.generated.resources.account_sign_out_dialog_title
import logdate.client.feature.core.generated.resources.account_sign_out_watch_synced
import logdate.client.feature.core.generated.resources.account_sign_out_watch_unknown
import logdate.client.feature.core.generated.resources.account_sign_out_watch_unsent
import logdate.client.feature.core.generated.resources.account_signed_out_body
import logdate.client.feature.core.generated.resources.account_signed_out_create
import logdate.client.feature.core.generated.resources.account_signed_out_sign_in
import logdate.client.feature.core.generated.resources.account_signed_out_title
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun SignOutConfirmationDialog(
    state: AccountUiState.SignedIn,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.account_sign_out_dialog_title), modifier = Modifier.headingText()) },
        text = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(Res.string.account_sign_out_confirm_message, state.server.displayName()))
                ContentSwap(targetState = state.watch, contentKey = { it::class }, label = "account_sign_out_watch") { watch ->
                    when (watch) {
                        WatchAtSignOut.None -> {}

                        WatchAtSignOut.Synced -> {
                            Text(stringResource(Res.string.account_sign_out_watch_synced))
                        }

                        is WatchAtSignOut.Unsent -> {
                            Text(pluralStringResource(Res.plurals.account_sign_out_watch_unsent, watch.count, watch.count))
                        }

                        WatchAtSignOut.Unknown -> {
                            Text(stringResource(Res.string.account_sign_out_watch_unknown))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.account_sign_out_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(UiRes.string.common_cancel))
            }
        },
    )
}

@Composable
internal fun SignedOutPrompt(destinations: AccountDestinations) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsDefaults.ContentHorizontalPadding, vertical = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(Res.string.account_signed_out_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.headingText(),
        )
        Text(
            stringResource(Res.string.account_signed_out_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = destinations.onSignIn, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
            Text(stringResource(Res.string.account_signed_out_sign_in))
        }
        OutlinedButton(onClick = destinations.onCreateAccount, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
            Text(stringResource(Res.string.account_signed_out_create))
        }
    }
}

internal fun ServerRow.displayName(): String = name ?: host
