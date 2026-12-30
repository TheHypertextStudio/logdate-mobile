@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.account_data_clear_action
import logdate.client.feature.core.generated.resources.clear_all_your_data_while_keeping_your_account
import logdate.client.feature.core.generated.resources.reset
import logdate.client.feature.core.generated.resources.reset_options
import logdate.client.feature.core.generated.resources.settings_reset_app_description
import logdate.client.feature.core.generated.resources.settings_reset_app_title
import org.jetbrains.compose.resources.stringResource

/**
 * Reset settings hub screen.
 *
 * Navigates to dedicated detail screens for each destructive action.
 */
@Composable
fun ResetSettingsScreen(
    onBack: () -> Unit,
    onNavigateToClearData: () -> Unit,
    onNavigateToResetApp: () -> Unit,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.reset),
        onBack = onBack,
        secondaryContent = {
            item {
                ResetSettingsListPane(
                    modifier = edgePadding,
                    onNavigateToClearData = onNavigateToClearData,
                    onNavigateToResetApp = onNavigateToResetApp,
                )
            }
        },
    ) {
        item {
            Column(
                modifier = edgePadding,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.clear_all_your_data_while_keeping_your_account),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.settings_reset_app_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResetSettingsListPane(
    modifier: Modifier = Modifier,
    onNavigateToClearData: () -> Unit,
    onNavigateToResetApp: () -> Unit,
) {
    SettingsSection(
        title = stringResource(Res.string.reset_options),
        modifier = modifier,
    ) {
        SettingsNavigationItem(
            title = stringResource(Res.string.account_data_clear_action),
            description = stringResource(Res.string.clear_all_your_data_while_keeping_your_account),
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null) },
            onClick = onNavigateToClearData,
            destructive = true,
        )
        SettingsNavigationItem(
            title = stringResource(Res.string.settings_reset_app_title),
            description = stringResource(Res.string.settings_reset_app_description),
            icon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
            onClick = onNavigateToResetApp,
            destructive = true,
        )
    }
}
