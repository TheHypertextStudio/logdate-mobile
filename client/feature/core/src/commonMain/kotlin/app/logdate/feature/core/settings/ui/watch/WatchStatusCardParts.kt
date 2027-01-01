@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_attention_not_sent
import logdate.client.feature.core.generated.resources.watch_attention_not_sent_description
import logdate.client.feature.core.generated.resources.watch_attention_set_up_again
import logdate.client.feature.core.generated.resources.watch_attention_set_up_again_description
import logdate.client.feature.core.generated.resources.watch_connected
import logdate.client.feature.core.generated.resources.watch_install_on_watch
import logdate.client.feature.core.generated.resources.watch_issue_not_responding_description
import logdate.client.feature.core.generated.resources.watch_issue_not_responding_title
import logdate.client.feature.core.generated.resources.watch_link_on_its_own
import logdate.client.feature.core.generated.resources.watch_link_through_phone
import logdate.client.feature.core.generated.resources.watch_linking_set_up_again_action
import logdate.client.feature.core.generated.resources.watch_linking_try_again
import logdate.client.feature.core.generated.resources.watch_out_of_range
import logdate.client.feature.core.generated.resources.watch_setup_troubleshoot_action
import logdate.client.feature.core.generated.resources.watch_setup_update_phone_description
import logdate.client.feature.core.generated.resources.watch_setup_update_phone_title
import logdate.client.feature.core.generated.resources.watch_setup_update_watch_description
import logdate.client.feature.core.generated.resources.watch_setup_update_watch_title
import logdate.client.feature.core.generated.resources.watch_sync_now
import logdate.client.feature.core.generated.resources.watch_sync_pending
import logdate.client.feature.core.generated.resources.watch_sync_up_to_date
import logdate.client.feature.core.generated.resources.watch_window_days
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReadyStatus(
    status: WatchStatus.Ready,
    onRequestSync: (() -> Unit)?,
) {
    WatchReportSurface {
        WatchNameRow(
            name = status.watchName,
            supporting = stringResource(if (status.nearby) Res.string.watch_connected else Res.string.watch_out_of_range),
            accent = if (status.nearby) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val lines =
            listOfNotNull(
                status.link?.let { link ->
                    when (link) {
                        WatchLinkLine.THROUGH_PHONE -> stringResource(Res.string.watch_link_through_phone)
                        WatchLinkLine.ON_ITS_OWN -> stringResource(Res.string.watch_link_on_its_own)
                    }
                },
                status.window?.let { stringResource(Res.string.watch_window_days, it.days) },
            )
        Presence(value = lines.takeIf { it.isNotEmpty() }) { shownLines ->
            Column(
                modifier =
                    Modifier.padding(
                        start = SettingsDefaults.CardPadding,
                        end = SettingsDefaults.CardPadding,
                        bottom = SettingsDefaults.CardPadding,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                shownLines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Presence(value = onRequestSync) { sync ->
            WatchSyncAction(
                statusText =
                    status.sync?.let {
                        if (it.waiting > 0) {
                            stringResource(Res.string.watch_sync_pending, it.waiting)
                        } else {
                            stringResource(Res.string.watch_sync_up_to_date)
                        }
                    },
                enabled = status.nearby,
                onClick = sync,
            )
        }
    }
}

@Composable
internal fun AttentionStatus(
    status: WatchStatus.NeedsAttention,
    onRequestSync: (() -> Unit)?,
    onBeginAssociation: () -> Unit = {},
    onDiagnostics: (() -> Unit)? = null,
    onRetry: () -> Unit = {},
    onInstallMissing: (String) -> Unit = {},
) {
    val (title, description) =
        when (val issue = status.issue) {
            WatchIssue.AppNotResponding -> {
                stringResource(Res.string.watch_issue_not_responding_title, status.watchName) to
                    stringResource(Res.string.watch_issue_not_responding_description)
            }

            WatchIssue.SetUpAgain -> {
                stringResource(Res.string.watch_attention_set_up_again) to
                    stringResource(Res.string.watch_attention_set_up_again_description)
            }

            is WatchIssue.CapturesNotSent -> {
                stringResource(Res.string.watch_attention_not_sent, issue.count) to
                    stringResource(Res.string.watch_attention_not_sent_description)
            }

            is WatchIssue.WatchUpdateRequired -> {
                stringResource(Res.string.watch_setup_update_watch_title, status.watchName) to
                    stringResource(Res.string.watch_setup_update_watch_description)
            }

            is WatchIssue.PhoneUpdateRequired -> {
                stringResource(Res.string.watch_setup_update_phone_title) to
                    stringResource(Res.string.watch_setup_update_phone_description)
            }
        }
    WatchReportSurface {
        WatchNameRow(name = status.watchName, supporting = title, accent = MaterialTheme.colorScheme.error)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.padding(
                    start = SettingsDefaults.CardPadding,
                    end = SettingsDefaults.CardPadding,
                    bottom = SettingsDefaults.CardPadding,
                ),
        )
        ContentSwap(targetState = status.issue, contentKey = { it::class }, label = "watch_attention_actions") { shownIssue ->
            when (shownIssue) {
                WatchIssue.AppNotResponding -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = SettingsDefaults.CardPadding,
                                    end = SettingsDefaults.CardPadding,
                                    bottom = SettingsDefaults.CardPadding,
                                ),
                        verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
                    ) {
                        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(Res.string.watch_linking_try_again))
                        }
                        Presence(value = status.nodeId) { nodeId ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_install_on_watch),
                                onClick = { onInstallMissing(nodeId) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Presence(value = onDiagnostics) { diagnostics ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_setup_troubleshoot_action),
                                onClick = diagnostics,
                                modifier = Modifier.fillMaxWidth(),
                                quiet = true,
                            )
                        }
                    }
                }

                WatchIssue.SetUpAgain -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = SettingsDefaults.CardPadding,
                                    end = SettingsDefaults.CardPadding,
                                    bottom = SettingsDefaults.CardPadding,
                                ),
                        verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
                    ) {
                        Button(onClick = onBeginAssociation, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(Res.string.watch_linking_set_up_again_action))
                        }
                        Presence(value = onDiagnostics) { diagnostics ->
                            StepSecondaryButton(
                                text = stringResource(Res.string.watch_setup_troubleshoot_action),
                                onClick = diagnostics,
                                modifier = Modifier.fillMaxWidth(),
                                quiet = true,
                            )
                        }
                    }
                }

                is WatchIssue.CapturesNotSent -> {
                    Presence(value = onRequestSync) { WatchSyncAction(statusText = null, enabled = status.nearby, onClick = it) }
                }

                is WatchIssue.WatchUpdateRequired,
                is WatchIssue.PhoneUpdateRequired,
                -> {
                    Presence(value = onDiagnostics) { diagnostics ->
                        StepSecondaryButton(
                            text = stringResource(Res.string.watch_setup_troubleshoot_action),
                            onClick = diagnostics,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = SettingsDefaults.CardPadding,
                                        end = SettingsDefaults.CardPadding,
                                        bottom = SettingsDefaults.CardPadding,
                                    ),
                            quiet = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchSyncAction(
    statusText: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    start = SettingsDefaults.CardPadding,
                    end = SettingsDefaults.CardPadding,
                    bottom = SettingsDefaults.CardPadding,
                ),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Presence(value = statusText, modifier = Modifier.weight(1f), axis = PresenceAxis.Horizontal) {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(Res.string.watch_sync_now))
        }
    }
}

@Composable
private fun WatchReportSurface(content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth()) {
        Column(content = content)
    }
}

@Composable
private fun WatchNameRow(
    name: String,
    supporting: String,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(SettingsDefaults.CardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(Icons.Rounded.Watch, contentDescription = null, tint = accent)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(text = supporting, style = MaterialTheme.typography.bodyMedium, color = accent)
        }
    }
}
