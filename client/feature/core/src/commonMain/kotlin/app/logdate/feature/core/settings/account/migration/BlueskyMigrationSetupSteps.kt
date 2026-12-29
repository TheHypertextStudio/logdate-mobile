@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsChoiceItem
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepProgress
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.flow.collectLatest
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_migration_advanced_description
import logdate.client.feature.core.generated.resources.bluesky_migration_advanced_toggle
import logdate.client.feature.core.generated.resources.bluesky_migration_change_handle
import logdate.client.feature.core.generated.resources.bluesky_migration_change_passkey
import logdate.client.feature.core.generated.resources.bluesky_migration_change_recovery_key
import logdate.client.feature.core.generated.resources.bluesky_migration_changes_title
import logdate.client.feature.core.generated.resources.bluesky_migration_code_label
import logdate.client.feature.core.generated.resources.bluesky_migration_code_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_body
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_cta
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_title
import logdate.client.feature.core.generated.resources.bluesky_migration_custom_pds_label
import logdate.client.feature.core.generated.resources.bluesky_migration_custom_pds_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_handle_label
import logdate.client.feature.core.generated.resources.bluesky_migration_handle_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_identifier_label
import logdate.client.feature.core.generated.resources.bluesky_migration_identifier_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_inspect_cta
import logdate.client.feature.core.generated.resources.bluesky_migration_media_items_count
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_full_body
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_full_over_quota
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_full_title
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_identity_body
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_identity_title
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_recommended
import logdate.client.feature.core.generated.resources.bluesky_migration_mode_section_title
import logdate.client.feature.core.generated.resources.bluesky_migration_password_label
import logdate.client.feature.core.generated.resources.bluesky_migration_password_privacy
import logdate.client.feature.core.generated.resources.bluesky_migration_review_body
import logdate.client.feature.core.generated.resources.bluesky_migration_review_title
import logdate.client.feature.core.generated.resources.bluesky_migration_signin_body
import logdate.client.feature.core.generated.resources.bluesky_migration_signin_title
import logdate.client.feature.core.generated.resources.bluesky_migration_stage_cta
import logdate.client.feature.core.generated.resources.bluesky_migration_summary_size_line
import logdate.client.feature.core.generated.resources.bluesky_migration_summary_size_unknown_line
import logdate.client.feature.core.generated.resources.bluesky_migration_summary_source_server
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SignInStep(
    state: BlueskyMigrationUiState.SignIn,
    actions: BlueskyMigrationActions,
) {
    val passwordState = remember { TextFieldState(state.password) }
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text.toString() }.collectLatest { actions.onPasswordChange(it) }
    }
    LaunchedEffect(state.password) {
        if (state.password.isEmpty() && passwordState.text.isNotEmpty()) {
            passwordState.edit { replace(0, length, "") }
        }
    }

    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_signin_title),
        supportingText = stringResource(Res.string.bluesky_migration_signin_body),
        onBack = actions.onClose,
        progress = StepProgress(current = 1, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.SwapHoriz, mark = StepMark(MaterialShapes.Pentagon, StepMarkTone.Secondary)) },
        actions = {
            StepPrimaryButton(
                text = stringResource(Res.string.bluesky_migration_inspect_cta),
                onClick = actions.onInspect,
                busy = state.isSubmitting,
                enabled = state.handle.isNotBlank() && state.password.isNotBlank(),
            )
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(value = state.error) { error ->
                InlineErrorBanner(message = migrationErrorMessage(error))
            }

            FilledTextField(
                value = state.handle,
                onValueChange = actions.onHandleChange,
                label = { Text(stringResource(Res.string.bluesky_migration_handle_label)) },
                placeholder = { Text(stringResource(Res.string.bluesky_migration_handle_placeholder)) },
                singleLine = true,
                enabled = !state.isSubmitting,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )

            SecureTextField(
                state = passwordState,
                label = { Text(stringResource(Res.string.bluesky_migration_password_label)) },
                enabled = !state.isSubmitting,
                shape = MaterialTheme.shapes.large,
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                onKeyboardAction = { actions.onInspect() },
                modifier = Modifier.fillMaxWidth(),
            )

            InfoLine(
                icon = Icons.Outlined.Lock,
                text = stringResource(Res.string.bluesky_migration_password_privacy),
            )

            MaterialContainer {
                SimpleSettingsItem(
                    title = stringResource(Res.string.bluesky_migration_advanced_toggle),
                    description = stringResource(Res.string.bluesky_migration_advanced_description),
                    leadingContent = { Icon(Icons.Outlined.Dns, contentDescription = null) },
                    enabled = !state.isSubmitting,
                    onClick = actions.onToggleAdvanced,
                    action = {
                        ContentSwap(targetState = state.showAdvanced, label = "advanced_chevron") { expanded ->
                            Icon(
                                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            }

            Presence(visible = state.showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    FilledTextField(
                        value = state.identifier,
                        onValueChange = actions.onIdentifierChange,
                        label = { Text(stringResource(Res.string.bluesky_migration_identifier_label)) },
                        placeholder = { Text(stringResource(Res.string.bluesky_migration_identifier_placeholder)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTextField(
                        value = state.sourcePdsUrl,
                        onValueChange = actions.onSourcePdsUrlChange,
                        label = { Text(stringResource(Res.string.bluesky_migration_custom_pds_label)) },
                        placeholder = { Text(stringResource(Res.string.bluesky_migration_custom_pds_placeholder)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions = KeyboardActions(onDone = { actions.onInspect() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

@Composable
internal fun ReviewModeStep(
    state: BlueskyMigrationUiState.ReviewMode,
    actions: BlueskyMigrationActions,
) {
    val inspection = state.inspection
    val estimatedLabel = inspection.estimatedRepoBytes?.let(::formatMigrationBytes)
    val quotaLabel = formatMigrationBytes(inspection.maxRepoBytes)
    val overQuota = state.isFullRepoOverQuota

    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_review_title),
        supportingText = stringResource(Res.string.bluesky_migration_review_body),
        onBack = actions.onBack.takeUnless { state.isStaging },
        progress = StepProgress(current = 2, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.CloudSync, mark = StepMark(MaterialShapes.Puffy)) },
        actions = {
            StepPrimaryButton(
                text = stringResource(Res.string.bluesky_migration_stage_cta),
                onClick = actions.onStage,
                busy = state.isStaging,
            )
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            Presence(value = state.error) { error ->
                InlineErrorBanner(message = migrationErrorMessage(error))
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = "@${inspection.handle}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.headingText(),
                )
                Text(
                    text = stringResource(Res.string.bluesky_migration_summary_source_server, state.sourceHost),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text =
                        if (estimatedLabel != null) {
                            stringResource(Res.string.bluesky_migration_summary_size_line, estimatedLabel, quotaLabel)
                        } else {
                            stringResource(Res.string.bluesky_migration_summary_size_unknown_line, quotaLabel)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overQuota) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text =
                        pluralStringResource(
                            Res.plurals.bluesky_migration_media_items_count,
                            inspection.blobCount,
                            inspection.blobCount,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsSection(title = stringResource(Res.string.bluesky_migration_mode_section_title)) {
                SettingsChoiceItem(
                    title = stringResource(Res.string.bluesky_migration_mode_identity_title),
                    description = stringResource(Res.string.bluesky_migration_mode_identity_body),
                    selected = state.selectedMode == BlueskyMigrationMode.IDENTITY_ONLY,
                    enabled = !state.isStaging,
                    onClick = { actions.onSelectMode(BlueskyMigrationMode.IDENTITY_ONLY) },
                    trailingContent = {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = stringResource(Res.string.bluesky_migration_mode_recommended),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = Spacing.xs, vertical = 2.dp),
                            )
                        }
                    },
                )

                val fullRepoDescription =
                    if (overQuota && estimatedLabel != null) {
                        stringResource(
                            Res.string.bluesky_migration_mode_full_over_quota,
                            quotaLabel,
                            estimatedLabel,
                        )
                    } else {
                        stringResource(Res.string.bluesky_migration_mode_full_body)
                    }
                SettingsChoiceItem(
                    title = stringResource(Res.string.bluesky_migration_mode_full_title),
                    description = fullRepoDescription,
                    selected = state.selectedMode == BlueskyMigrationMode.FULL_REPO,
                    enabled = !state.isStaging && !overQuota,
                    onClick = { actions.onSelectMode(BlueskyMigrationMode.FULL_REPO) },
                )
            }

            // Extra trailing space keeps the last choice row clear of StepScaffold's bottom scroll fade.
            Spacer(modifier = Modifier.height(Spacing.xl))
        }
    }
}

@Composable
internal fun ConfirmDirectoryStep(
    state: BlueskyMigrationUiState.ConfirmDirectory,
    actions: BlueskyMigrationActions,
) {
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_confirm_title),
        supportingText = stringResource(Res.string.bluesky_migration_confirm_body, state.sourceHost),
        onBack = actions.onBack.takeUnless { state.isCompleting },
        progress = StepProgress(current = 3, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.Key, mark = StepMark(MaterialShapes.Clover4Leaf)) },
        actions = {
            StepPrimaryButton(
                text = stringResource(Res.string.bluesky_migration_confirm_cta),
                onClick = actions.onConfirm,
                busy = state.isCompleting,
                enabled = state.plcToken.isNotBlank(),
            )
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            Presence(value = state.error) { error ->
                InlineErrorBanner(message = migrationErrorMessage(error))
            }

            FilledTextField(
                value = state.plcToken,
                onValueChange = actions.onPlcTokenChange,
                label = { Text(stringResource(Res.string.bluesky_migration_code_label)) },
                placeholder = { Text(stringResource(Res.string.bluesky_migration_code_placeholder)) },
                singleLine = true,
                enabled = !state.isCompleting,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { actions.onConfirm() }),
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.bluesky_migration_changes_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.headingText(),
                )
                ExplanationRow(
                    icon = Icons.Outlined.AlternateEmail,
                    text = stringResource(Res.string.bluesky_migration_change_handle, state.staged.handle),
                )
                ExplanationRow(
                    icon = Icons.Outlined.Key,
                    text = stringResource(Res.string.bluesky_migration_change_recovery_key),
                )
                ExplanationRow(
                    icon = Icons.Outlined.VerifiedUser,
                    text = stringResource(Res.string.bluesky_migration_change_passkey),
                )
            }

            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun ExplanationRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(20.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
