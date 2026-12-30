@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_troubleshooting
import logdate.client.feature.core.generated.resources.watch_troubleshooting_common_issues
import logdate.client.feature.core.generated.resources.watch_troubleshooting_install
import logdate.client.feature.core.generated.resources.watch_troubleshooting_open
import logdate.client.feature.core.generated.resources.watch_troubleshooting_pair
import logdate.client.feature.core.generated.resources.watch_troubleshooting_tips
import logdate.client.feature.core.generated.resources.watch_troubleshooting_watch_app
import org.jetbrains.compose.resources.stringResource

/**
 * Troubleshooting screen for watch connection and sync issues.
 *
 * Receives a shared [WatchSettingsViewModel] from the parent navigation graph
 * to avoid creating a duplicate ViewModel with its own Wearable API listeners.
 */
@Composable
fun WatchTroubleshootingScreen(
    onBack: () -> Unit,
    viewModel: WatchSettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val requestFailure by viewModel.requestFailure.collectAsStateWithLifecycle()

    WatchTroubleshootingContent(
        connectionState = connectionState,
        requestFailure = requestFailure,
        onBack = onBack,
        onBeginAssociation = viewModel::beginAssociation,
        onInstallOnWatch = viewModel::installAppOnWatch,
        onOpenOnWatch = viewModel::openAppOnWatch,
        modifier = modifier,
    )
}

@Composable
fun WatchTroubleshootingContent(
    connectionState: WatchConnectionState,
    requestFailure: WatchRequestFailure?,
    onBack: () -> Unit,
    onBeginAssociation: () -> Unit,
    onInstallOnWatch: () -> Unit,
    onOpenOnWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsScaffold(
        title = stringResource(Res.string.watch_troubleshooting),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item(key = "tips") { TroubleshootingTips() }
        },
    ) {
        item(key = "actions") {
            WatchTroubleshootingActions(
                connectionState = connectionState,
                requestFailure = requestFailure,
                onBeginAssociation = onBeginAssociation,
                onInstallOnWatch = onInstallOnWatch,
                onOpenOnWatch = onOpenOnWatch,
            )
        }
    }
}

@Composable
private fun WatchTroubleshootingActions(
    connectionState: WatchConnectionState,
    requestFailure: WatchRequestFailure?,
    onBeginAssociation: () -> Unit,
    onInstallOnWatch: () -> Unit,
    onOpenOnWatch: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        SettingsSection(title = stringResource(Res.string.watch_troubleshooting_watch_app)) {
            SimpleSettingsItem(
                title = stringResource(Res.string.watch_troubleshooting_pair),
                description = null,
                onClick = onBeginAssociation,
                enabled =
                    connectionState is WatchConnectionState.NeedsAssociation ||
                        connectionState is WatchConnectionState.NoPairedWatch,
                leadingContent = { Icon(Icons.Rounded.Info, contentDescription = null) },
                action = {},
            )
            Presence(visible = connectionState is WatchConnectionState.AppNotInstalled) {
                SimpleSettingsItem(
                    title = stringResource(Res.string.watch_troubleshooting_install),
                    description = null,
                    onClick = onInstallOnWatch,
                    leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    action = {},
                )
            }
            SimpleSettingsItem(
                title = stringResource(Res.string.watch_troubleshooting_open),
                description = null,
                onClick = onOpenOnWatch,
                enabled = connectionState is WatchConnectionState.Connected || connectionState is WatchConnectionState.AppUnknown,
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                action = {},
            )
        }
        Presence(value = requestFailure) { WatchRequestFailureMessage(it) }
    }
}

@Composable
private fun TroubleshootingTips() {
    SettingsSummaryCard(
        title = stringResource(Res.string.watch_troubleshooting_common_issues),
        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
    ) {
        SettingsFactRow(
            icon = Icons.Rounded.Info,
            text = stringResource(Res.string.watch_troubleshooting_tips),
        )
    }
}
