@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberSystemReduceMotion
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.diagnostic_reporting_consent_body
import logdate.client.feature.core.generated.resources.diagnostic_reporting_consent_title
import logdate.client.feature.core.generated.resources.diagnostic_reporting_delete
import logdate.client.feature.core.generated.resources.diagnostic_reporting_delete_body
import logdate.client.feature.core.generated.resources.diagnostic_reporting_delete_title
import logdate.client.feature.core.generated.resources.diagnostic_reporting_deleted
import logdate.client.feature.core.generated.resources.diagnostic_reporting_description
import logdate.client.feature.core.generated.resources.diagnostic_reporting_destination
import logdate.client.feature.core.generated.resources.diagnostic_reporting_logs_notice
import logdate.client.feature.core.generated.resources.diagnostic_reporting_pending
import logdate.client.feature.core.generated.resources.diagnostic_reporting_title
import logdate.client.feature.core.generated.resources.diagnostic_reporting_unavailable
import logdate.client.feature.core.generated.resources.diagnostic_state_check
import logdate.client.feature.core.generated.resources.diagnostic_state_delete_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_delete_prepare_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_delete_preparing
import logdate.client.feature.core.generated.resources.diagnostic_state_deleting
import logdate.client.feature.core.generated.resources.diagnostic_state_disable_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_enable_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_loading
import logdate.client.feature.core.generated.resources.diagnostic_state_read_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_toggle_prepare_failed
import logdate.client.feature.core.generated.resources.diagnostic_state_toggle_preparing
import logdate.client.feature.core.generated.resources.diagnostic_state_toggle_saving
import logdate.client.feature.core.generated.resources.settings_retry_action
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_confirm
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun AutomaticDiagnosticReportingSection(viewModel: AutomaticDiagnosticReportingViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AutomaticDiagnosticReportingContent(
        state,
        viewModel::refresh,
        viewModel::setEnabled,
        viewModel::retryToggle,
        viewModel::requestDelete,
        viewModel::retryDelete,
        viewModel::confirmToggle,
        viewModel::cancelToggleConsent,
        viewModel::confirmDelete,
        viewModel::cancelDeleteConsent,
    )
}

@Composable
internal fun AutomaticDiagnosticReportingContent(
    state: AutomaticDiagnosticReportingState,
    onRefresh: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onRetryToggle: () -> Unit,
    onRequestDelete: () -> Unit,
    onRetryDelete: () -> Unit,
    onConfirmToggle: () -> Unit,
    onCancelToggle: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
) {
    val reduceMotion by rememberSystemReduceMotion()
    SettingsSection(title = stringResource(Res.string.diagnostic_reporting_title)) {
        Column(
            Modifier.padding(16.dp).animateContentSize(tween(if (reduceMotion) 0 else 160)),
            verticalArrangement = PresenceArrangement.spacedBy(8.dp),
        ) {
            Presence(value = state.availability.takeIf { it !is ReportingAvailability.Available }) { pending ->
                ContentSwap(targetState = pending, contentKey = { it::class }) { availability ->
                    when (availability) {
                        is ReportingAvailability.Loading -> {
                            Text(stringResource(Res.string.diagnostic_state_loading))
                        }

                        is ReportingAvailability.Unavailable -> {
                            ReportingFailure(
                                stringResource(Res.string.diagnostic_state_read_failed),
                                !state.isBusy,
                                onRefresh,
                            )
                        }

                        ReportingAvailability.NotLoaded -> {
                            TextButton(
                                onClick = onRefresh,
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.diagnostic_state_check)) }
                        }

                        is ReportingAvailability.Available -> {
                        }
                    }
                }
            }
            Presence(value = state.settings) { settings ->
                Column(verticalArrangement = PresenceArrangement.spacedBy(8.dp)) {
                    Presence(value = settings.destination) { destination ->
                        Text(stringResource(Res.string.diagnostic_reporting_destination, destination))
                    }
                    ContentSwap(targetState = settings.available || settings.enabled) { offered ->
                        if (offered) {
                            Column(verticalArrangement = PresenceArrangement.spacedBy(8.dp)) {
                                ToggleSettingsItem(
                                    title = stringResource(Res.string.diagnostic_reporting_title),
                                    description = stringResource(Res.string.diagnostic_reporting_description),
                                    checked = settings.enabled,
                                    enabled = !state.isBusy,
                                    onCheckedChange = onSetEnabled,
                                )
                                Presence(value = state.toggle.takeIf { it.isShownInline() }) { inlineToggle ->
                                    ContentSwap(targetState = inlineToggle, contentKey = { it::class }) { toggle ->
                                        when (toggle) {
                                            ReportingToggleOperation.Preparing -> {
                                                Text(stringResource(Res.string.diagnostic_state_toggle_preparing))
                                            }

                                            is ReportingToggleOperation.Saving -> {
                                                Text(stringResource(Res.string.diagnostic_state_toggle_saving))
                                            }

                                            is ReportingToggleOperation.Failed -> {
                                                val message =
                                                    when (toggle.reason) {
                                                        ReportingToggleFailure.PREPARE -> Res.string.diagnostic_state_toggle_prepare_failed
                                                        ReportingToggleFailure.ENABLE -> Res.string.diagnostic_state_enable_failed
                                                        ReportingToggleFailure.DISABLE -> Res.string.diagnostic_state_disable_failed
                                                    }
                                                ReportingFailure(stringResource(message), !state.isBusy, onRetryToggle)
                                            }

                                            else -> {
                                            }
                                        }
                                    }
                                }
                                Presence(value = settings.pendingReports.takeIf { it > 0 }) { pendingReports ->
                                    Text(stringResource(Res.string.diagnostic_reporting_pending, pendingReports))
                                }
                                TextButton(
                                    enabled = settings.available && !state.isBusy,
                                    onClick = onRequestDelete,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    val label =
                                        when (state.deletion) {
                                            ReportingDeleteOperation.Preparing -> Res.string.diagnostic_state_delete_preparing
                                            ReportingDeleteOperation.Deleting -> Res.string.diagnostic_state_deleting
                                            else -> Res.string.diagnostic_reporting_delete
                                        }
                                    Text(stringResource(label))
                                }
                                Presence(
                                    value =
                                        state.deletion.takeIf {
                                            it is ReportingDeleteOperation.Failed ||
                                                it == ReportingDeleteOperation.Deleted
                                        },
                                ) { outcome ->
                                    ContentSwap(targetState = outcome, contentKey = { it::class }) { deletion ->
                                        when (deletion) {
                                            is ReportingDeleteOperation.Failed -> {
                                                ReportingFailure(
                                                    stringResource(
                                                        if (deletion.reason ==
                                                            ReportingDeleteFailure.PREPARE
                                                        ) {
                                                            Res.string.diagnostic_state_delete_prepare_failed
                                                        } else {
                                                            Res.string.diagnostic_state_delete_failed
                                                        },
                                                    ),
                                                    !state.isBusy,
                                                    onRetryDelete,
                                                )
                                            }

                                            ReportingDeleteOperation.Deleted -> {
                                                Text(stringResource(Res.string.diagnostic_reporting_deleted))
                                            }

                                            else -> {
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(stringResource(Res.string.diagnostic_reporting_unavailable))
                        }
                    }
                }
            }
            Text(stringResource(Res.string.diagnostic_reporting_logs_notice))
        }
    }
    val toggle = state.toggle as? ReportingToggleOperation.AwaitingConsent
    val deletion = state.deletion as? ReportingDeleteOperation.AwaitingConsent
    // The destination, and whether the consent is for deleting reports rather than turning reporting on or off.
    val consent: Pair<String, Boolean>? =
        when {
            toggle != null -> toggle.approval.destination to false
            deletion != null -> deletion.approval.destination to true
            else -> null
        }
    consent?.let { (destination, delete) ->
        ReportingConsentDialog(
            destination,
            delete,
            if (delete) onConfirmDelete else onConfirmToggle,
            if (delete) onCancelDelete else onCancelToggle,
        )
    }
}

/** Whether the toggle operation shows its progress or failure inside the section rather than in a dialog. */
private fun ReportingToggleOperation.isShownInline(): Boolean =
    this == ReportingToggleOperation.Preparing || this is ReportingToggleOperation.Saving ||
        this is ReportingToggleOperation.Failed

@Composable
private fun ReportingFailure(
    message: String,
    enabled: Boolean,
    onRetry: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            message,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(
            onClick = onRetry,
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(Res.string.settings_retry_action)) }
    }
}

@Composable
private fun ReportingConsentDialog(
    destination: String,
    delete: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (delete) Res.string.diagnostic_reporting_delete_title else Res.string.diagnostic_reporting_consent_title,
                ),
            )
        },
        text = {
            Text(
                stringResource(
                    if (delete) Res.string.diagnostic_reporting_delete_body else Res.string.diagnostic_reporting_consent_body,
                    destination,
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(UiRes.string.common_confirm)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(UiRes.string.common_cancel)) }
        },
    )
}
