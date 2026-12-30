@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.Spacing
import app.logdate.ui.watch.rememberBluetoothSettingsLauncher
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_app_not_installed
import logdate.client.feature.core.generated.resources.watch_app_not_installed_description
import logdate.client.feature.core.generated.resources.watch_association_pending
import logdate.client.feature.core.generated.resources.watch_association_pending_description
import logdate.client.feature.core.generated.resources.watch_discovery_unavailable
import logdate.client.feature.core.generated.resources.watch_install_on_watch
import logdate.client.feature.core.generated.resources.watch_loading
import logdate.client.feature.core.generated.resources.watch_needs_association
import logdate.client.feature.core.generated.resources.watch_needs_association_description
import logdate.client.feature.core.generated.resources.watch_no_paired
import logdate.client.feature.core.generated.resources.watch_no_paired_description
import logdate.client.feature.core.generated.resources.watch_pair_watch
import logdate.client.feature.core.generated.resources.watch_setup_already_installed_action
import logdate.client.feature.core.generated.resources.watch_setup_install_action
import logdate.client.feature.core.generated.resources.watch_setup_open_action
import logdate.client.feature.core.generated.resources.watch_setup_troubleshoot_action
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_action
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_description
import logdate.client.feature.core.generated.resources.watch_step_bluetooth_title
import logdate.client.feature.core.generated.resources.watch_unknown_description
import logdate.client.feature.core.generated.resources.watch_unknown_title
import logdate.client.feature.core.generated.resources.watch_unsupported
import logdate.client.feature.core.generated.resources.watch_v2_check_again
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The card at the top of the Watch page: what the phone knows about its watch, and the next step. */
@Composable
internal fun WatchStatusCard(
    status: WatchStatus?,
    requestFailure: WatchRequestFailure?,
    onBeginAssociation: () -> Unit,
    onInstallOnWatch: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestSync: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    onConfirmMissing: (String) -> Unit = {},
    onOpenOnWatch: (() -> Unit)? = null,
    onDiagnostics: (() -> Unit)? = null,
) {
    MaterialContainer(modifier = modifier.testTag("watch_status_card")) {
        ContentSwap(
            targetState = status,
            contentKey = { it?.let { shown -> shown::class } },
            label = "watch_status_card",
        ) { shownStatus ->
            when (shownStatus) {
                null -> {
                    LookingForWatch()
                }

                WatchStatus.Unsupported -> {
                    CenteredStatus(
                        icon = Icons.Rounded.Watch,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(Res.string.watch_unsupported),
                    )
                }

                is WatchStatus.Unknown -> {
                    CenteredStatus(
                        icon = Icons.Rounded.Watch,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title =
                            shownStatus.watchName?.let { stringResource(Res.string.watch_unknown_title, it) }
                                ?: stringResource(Res.string.watch_discovery_unavailable),
                        description = stringResource(Res.string.watch_unknown_description),
                    ) {
                        WatchUnknownActions(
                            status = shownStatus,
                            onRetry = onRetry,
                            onConfirmMissing = onConfirmMissing,
                            onOpenOnWatch = onOpenOnWatch,
                            onDiagnostics = onDiagnostics,
                        )
                        Presence(value = requestFailure) { WatchRequestFailureMessage(it) }
                    }
                }

                WatchStatus.BluetoothOff -> {
                    val openBluetooth = rememberBluetoothSettingsLauncher()
                    CenteredStatus(
                        icon = Icons.Rounded.Watch,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(Res.string.watch_step_bluetooth_title),
                        description = stringResource(Res.string.watch_step_bluetooth_description),
                    ) {
                        Presence(value = openBluetooth) { open ->
                            Button(onClick = { open() }, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(Res.string.watch_step_bluetooth_action))
                            }
                        }
                    }
                }

                WatchStatus.NoWatch -> {
                    CenteredStatus(
                        icon = Icons.Rounded.Watch,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(Res.string.watch_no_paired),
                        description = stringResource(Res.string.watch_no_paired_description),
                    ) { WatchSystemSetupButton() }
                }

                is WatchStatus.SettingUp -> {
                    SettingUpStatus(shownStatus.step, onBeginAssociation)
                }

                is WatchStatus.NotInstalled -> {
                    CenteredStatus(
                        icon = Icons.Rounded.Download,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = stringResource(Res.string.watch_app_not_installed),
                        description = stringResource(Res.string.watch_app_not_installed_description, shownStatus.watchName),
                    ) {
                        Button(onClick = onInstallOnWatch, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(Res.string.watch_install_on_watch))
                        }
                        Presence(value = requestFailure) { WatchRequestFailureMessage(it) }
                    }
                }

                is WatchStatus.Ready -> {
                    ReadyStatus(shownStatus, onRequestSync)
                }

                is WatchStatus.NeedsAttention -> {
                    AttentionStatus(shownStatus, onRequestSync, onBeginAssociation, onDiagnostics, onRetry, onConfirmMissing)
                }
            }
        }
    }
}

@Composable
private fun LookingForWatch() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize))
        Text(text = stringResource(Res.string.watch_loading), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SettingUpStatus(
    step: WatchSetupStep,
    onBeginAssociation: () -> Unit,
) {
    ContentSwap(targetState = step, contentKey = { it::class }, label = "watch_setting_up_status") { shownStep ->
        when (shownStep) {
            is WatchSetupStep.PairWithPhone -> {
                CenteredStatus(
                    icon = Icons.Rounded.Watch,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(Res.string.watch_needs_association),
                    description = stringResource(Res.string.watch_needs_association_description, shownStep.watchName),
                ) {
                    Button(onClick = onBeginAssociation, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(Res.string.watch_pair_watch))
                    }
                }
            }

            is WatchSetupStep.ConfirmOnPhone -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    LoadingIndicator(modifier = Modifier.size(Spacing.xxl))
                    Text(text = stringResource(Res.string.watch_association_pending), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(Res.string.watch_association_pending_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is WatchSetupStep.Linking -> {
                val copy = watchLinkingCopy(shownStep)
                CenteredStatus(
                    icon = Icons.Rounded.Watch,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = copy.title,
                    description = copy.description,
                ) {
                    ContentSwap(targetState = copy.action, contentAlignment = Alignment.Center, label = "watch_linking_action") { action ->
                        if (action == null) {
                            LoadingIndicator(modifier = Modifier.size(Spacing.xxl))
                        } else {
                            Button(onClick = onBeginAssociation, shapes = ButtonDefaults.shapes()) { Text(action) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenteredStatus(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(SettingsDefaults.EntityAvatarSize), tint = iconTint)
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Presence(value = description) {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

@Composable
fun WatchUnknownActions(
    status: WatchStatus.Unknown,
    onRetry: () -> Unit,
    onConfirmMissing: (String) -> Unit,
    prominent: Boolean = false,
    onOpenOnWatch: (() -> Unit)? = null,
    onDiagnostics: (() -> Unit)? = null,
) {
    val nodeId = status.nodeId
    val offerInstallFirst = nodeId != null && !status.knownInstalled
    val primaryAction: () -> Unit =
        when {
            offerInstallFirst -> {
                { onConfirmMissing(nodeId) }
            }

            nodeId != null && onOpenOnWatch != null -> {
                onOpenOnWatch
            }

            else -> {
                onRetry
            }
        }
    val primaryLabel =
        stringResource(
            when {
                offerInstallFirst -> Res.string.watch_setup_install_action
                nodeId != null && onOpenOnWatch != null -> Res.string.watch_setup_open_action
                else -> Res.string.watch_v2_check_again
            },
        )
    ContentSwap(targetState = prominent, contentAlignment = Alignment.TopCenter, label = "watch_unknown_primary") { stepButton ->
        if (stepButton) {
            StepPrimaryButton(text = primaryLabel, onClick = primaryAction)
        } else {
            Button(onClick = primaryAction, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text(primaryLabel) }
        }
    }
    val secondaryAction: Pair<StringResource, () -> Unit>? =
        when {
            offerInstallFirst && onOpenOnWatch != null -> Res.string.watch_setup_already_installed_action to onOpenOnWatch
            onDiagnostics != null -> Res.string.watch_setup_troubleshoot_action to onDiagnostics
            else -> null
        }
    Presence(value = secondaryAction) { action ->
        ContentSwap(targetState = action, contentKey = { it.first }, label = "watch_unknown_secondary") { (label, onClick) ->
            StepSecondaryButton(text = stringResource(label), onClick = onClick, modifier = Modifier.fillMaxWidth(), quiet = true)
        }
    }
}
