@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.logdate.feature.core.settings.ui.dialogs.ResetAppConfirmationDialog
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.action_reset_app
import logdate.client.feature.core.generated.resources.reset_app_explanation
import logdate.client.feature.core.generated.resources.settings_reset_app_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ResetAppSettingsScreen(
    onBack: () -> Unit,
    onAppReset: () -> Unit,
    viewModel: DangerZoneSettingsViewModel = koinViewModel(),
) {
    ResetAppSettingsContent(
        onBack = onBack,
        onAppReset = { viewModel.resetApp { onAppReset() } },
    )
}

@Composable
fun ResetAppSettingsContent(
    onBack: () -> Unit,
    onAppReset: () -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)

    SettingsScaffold(
        title = stringResource(Res.string.settings_reset_app_title),
        onBack = onBack,
        secondaryContent = {
            item {
                Column(modifier = edgePadding, verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    OutlinedButton(
                        onClick = { showDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.action_reset_app))
                    }
                }
            }
        },
    ) {
        item {
            Text(
                text = stringResource(Res.string.reset_app_explanation),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = edgePadding,
            )
        }
    }

    if (showDialog) {
        ResetAppConfirmationDialog(
            onDismissRequest = { showDialog = false },
            onConfirmation = {
                onAppReset()
                showDialog = false
            },
        )
    }
}
