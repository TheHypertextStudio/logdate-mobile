@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.core.settings.ui.DiagnosticsPreviewDialog
import app.logdate.ui.common.ModalBottomSheet
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.Spacing
import io.github.aakira.napier.Napier
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.feedback_app_details_title
import logdate.client.feature.core.generated.resources.feedback_contact_support
import logdate.client.feature.core.generated.resources.feedback_diagnostics_description
import logdate.client.feature.core.generated.resources.feedback_diagnostics_preview
import logdate.client.feature.core.generated.resources.feedback_diagnostics_preview_description
import logdate.client.feature.core.generated.resources.feedback_diagnostics_title
import logdate.client.feature.core.generated.resources.feedback_email_prompt
import logdate.client.feature.core.generated.resources.feedback_failed
import logdate.client.feature.core.generated.resources.feedback_failure_body
import logdate.client.feature.core.generated.resources.feedback_included_title
import logdate.client.feature.core.generated.resources.feedback_open_support_page
import logdate.client.feature.core.generated.resources.feedback_report_failed
import logdate.client.feature.core.generated.resources.feedback_send_title
import logdate.client.feature.core.generated.resources.feedback_sheet_body
import logdate.client.feature.core.generated.resources.feedback_write_email
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Lets a person write to support from their own mail app. The email carries app and system details;
 * the redacted diagnostic report is attached only when they turn it on for this message.
 */
@Composable
fun FeedbackSheet(
    topic: FeedbackTopic,
    onDismiss: () -> Unit,
    viewModel: FeedbackViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prompt = stringResource(Res.string.feedback_email_prompt)
    val uriHandler = LocalUriHandler.current
    DisposableEffect(viewModel) { onDispose { viewModel.reset() } }
    LaunchedEffect(state.delivery) {
        if (state.delivery == FeedbackDelivery.EMAIL || state.delivery == FeedbackDelivery.SUPPORT_PAGE) onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        FeedbackSheetContent(
            state = state,
            topic = topic,
            onIncludeDiagnosticsChange = viewModel::setIncludeDiagnostics,
            onWriteEmail = { viewModel.send(topic, prompt) },
            onOpenSupportPage = {
                try {
                    uriHandler.openUri(FeedbackMessages.SUPPORT_PAGE)
                    onDismiss()
                } catch (_: Exception) {
                    Napier.w("Could not open the support page")
                    viewModel.supportPageUnavailable()
                }
            },
        )
    }
}

@Composable
fun FeedbackSheetContent(
    state: FeedbackUiState,
    topic: FeedbackTopic,
    onIncludeDiagnosticsChange: (Boolean) -> Unit,
    onWriteEmail: () -> Unit,
    onOpenSupportPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPreview by remember { mutableStateOf(false) }
    val failure = topic != FeedbackTopic.GENERAL
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            FeedbackEmblem(failure)
            Text(
                stringResource(if (failure) Res.string.feedback_contact_support else Res.string.feedback_send_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(if (failure) Res.string.feedback_failure_body else Res.string.feedback_sheet_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsSection(title = stringResource(Res.string.feedback_included_title)) {
            SimpleSettingsItem(
                title = stringResource(Res.string.feedback_app_details_title),
                description = state.details.summaryLine(),
                leadingContent = { Icon(Icons.Outlined.PhoneAndroid, contentDescription = null) },
                action = {},
            )
            Presence(visible = state.canAttachDiagnostics) {
                ToggleSettingsItem(
                    title = stringResource(Res.string.feedback_diagnostics_title),
                    description = stringResource(Res.string.feedback_diagnostics_description),
                    checked = state.includeDiagnostics,
                    onCheckedChange = onIncludeDiagnosticsChange,
                    enabled = !state.sending,
                )
            }
            Presence(visible = state.canAttachDiagnostics && state.includeDiagnostics) {
                SimpleSettingsItem(
                    title = stringResource(Res.string.feedback_diagnostics_preview),
                    description = stringResource(Res.string.feedback_diagnostics_preview_description),
                    leadingContent = {
                        Icon(
                            Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = { showPreview = true },
                    enabled = state.diagnosticsPreview != null && !state.sending,
                    action = {},
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val problem =
                when (state.delivery) {
                    FeedbackDelivery.FAILED -> {
                        stringResource(
                            Res.string.feedback_failed,
                            FeedbackMessages.SUPPORT_ADDRESS,
                        )
                    }

                    FeedbackDelivery.REPORT_FAILED -> {
                        stringResource(Res.string.feedback_report_failed)
                    }

                    else -> {
                        null
                    }
                }
            Presence(value = problem) { shown ->
                SelectionContainer {
                    Text(
                        shown,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            StepPrimaryButton(
                text = stringResource(Res.string.feedback_write_email),
                onClick = onWriteEmail,
                busy = state.sending,
            )
            StepSecondaryButton(
                text = stringResource(Res.string.feedback_open_support_page),
                onClick = onOpenSupportPage,
                enabled = !state.sending,
            )
        }
    }
    if (showPreview) {
        DiagnosticsPreviewDialog(preview = state.diagnosticsPreview, onDismiss = { showPreview = false })
    }
}

@Composable
private fun FeedbackEmblem(failure: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(72.dp),
        shape = if (failure) MaterialShapes.Clover4Leaf.toShape() else MaterialShapes.Cookie9Sided.toShape(),
        color = if (failure) colors.tertiaryContainer else colors.primaryContainer,
        contentColor = if (failure) colors.onTertiaryContainer else colors.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (failure) Icons.Rounded.SupportAgent else Icons.Rounded.Feedback,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

private fun FeedbackDetails.summaryLine(): String = listOfNotNull(appLine, systemLine, device).joinToString(" · ")
