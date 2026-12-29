@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.MaterialCard
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsRow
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
import logdate.client.feature.core.generated.resources.bluesky_migration_advanced_toggle
import logdate.client.feature.core.generated.resources.bluesky_migration_custom_pds_label
import logdate.client.feature.core.generated.resources.bluesky_migration_custom_pds_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_handle_label
import logdate.client.feature.core.generated.resources.bluesky_migration_handle_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_handle_prefix
import logdate.client.feature.core.generated.resources.bluesky_migration_hide_password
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
import logdate.client.feature.core.generated.resources.bluesky_migration_password_label
import logdate.client.feature.core.generated.resources.bluesky_migration_password_privacy
import logdate.client.feature.core.generated.resources.bluesky_migration_review_body
import logdate.client.feature.core.generated.resources.bluesky_migration_review_title
import logdate.client.feature.core.generated.resources.bluesky_migration_show_password
import logdate.client.feature.core.generated.resources.bluesky_migration_signin_body
import logdate.client.feature.core.generated.resources.bluesky_migration_signin_title
import logdate.client.feature.core.generated.resources.bluesky_migration_stage_cta
import logdate.client.feature.core.generated.resources.bluesky_migration_summary_size_only
import logdate.client.feature.core.generated.resources.bluesky_migration_summary_size_unknown_only
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SignInStep(
    state: BlueskyMigrationUiState.SignIn,
    actions: BlueskyMigrationActions,
) {
    val passwordState = remember { TextFieldState(state.password) }
    var showPassword by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (state.showAdvanced) 180f else 0f,
        label = "migration_advanced_chevron",
    )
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
                prefix = { Text(stringResource(Res.string.bluesky_migration_handle_prefix)) },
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
                textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                trailingIcon = {
                    val description =
                        stringResource(
                            if (showPassword) Res.string.bluesky_migration_hide_password else Res.string.bluesky_migration_show_password,
                        )
                    IconButton(onClick = { showPassword = !showPassword }, enabled = !state.isSubmitting) {
                        Icon(
                            imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = description,
                        )
                    }
                },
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

            Text(
                text = stringResource(Res.string.bluesky_migration_password_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TextButton(
                onClick = actions.onToggleAdvanced,
                enabled = !state.isSubmitting,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.Start),
            ) {
                Text(stringResource(Res.string.bluesky_migration_advanced_toggle))
                Spacer(modifier = Modifier.size(Spacing.xs))
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).rotate(chevronRotation),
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
    val initial = inspection.handle.firstOrNull()?.uppercase() ?: stringResource(Res.string.bluesky_migration_handle_prefix)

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
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(value = state.error) { error ->
                InlineErrorBanner(message = migrationErrorMessage(error))
            }

            MaterialCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentPadding = Spacing.lg,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text(
                                text = "@${inspection.handle}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.headingText(),
                            )
                            Text(
                                text = state.sourceHost,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { state.quotaFraction },
                        color = if (overQuota) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor =
                            if (overQuota) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text =
                                if (estimatedLabel != null) {
                                    stringResource(Res.string.bluesky_migration_summary_size_only, estimatedLabel, quotaLabel)
                                } else {
                                    stringResource(Res.string.bluesky_migration_summary_size_unknown_only, quotaLabel)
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
                }
            }

            MaterialContainer {
                MigrationModeRow(
                    title = stringResource(Res.string.bluesky_migration_mode_identity_title),
                    description = stringResource(Res.string.bluesky_migration_mode_identity_body),
                    badge = stringResource(Res.string.bluesky_migration_mode_recommended),
                    selected = state.selectedMode == BlueskyMigrationMode.IDENTITY_ONLY,
                    enabled = !state.isStaging,
                    descriptionIsError = false,
                    onClick = { actions.onSelectMode(BlueskyMigrationMode.IDENTITY_ONLY) },
                )
                MigrationModeRow(
                    title = stringResource(Res.string.bluesky_migration_mode_full_title),
                    description =
                        if (overQuota) {
                            stringResource(Res.string.bluesky_migration_mode_full_over_quota, quotaLabel)
                        } else {
                            stringResource(Res.string.bluesky_migration_mode_full_body)
                        },
                    badge = null,
                    selected = state.selectedMode == BlueskyMigrationMode.FULL_REPO,
                    enabled = !state.isStaging && !overQuota,
                    descriptionIsError = overQuota,
                    onClick = { actions.onSelectMode(BlueskyMigrationMode.FULL_REPO) },
                )
            }

            Spacer(modifier = Modifier.height(Spacing.xl))
        }
    }
}

@Composable
private fun MigrationModeRow(
    title: String,
    description: String,
    badge: String?,
    selected: Boolean,
    enabled: Boolean,
    descriptionIsError: Boolean,
    onClick: () -> Unit,
) {
    SettingsRow(
        selected = selected,
        enabled = enabled,
        modifier = Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        headlineContent = {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Text(title)
                Presence(value = badge) { label ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
                        )
                    }
                }
            }
        },
        supportingContent = {
            // Keep over-quota reasons at full readable contrast even when the choice cannot be tapped.
            Text(
                text = description,
                color = if (descriptionIsError) MaterialTheme.colorScheme.error else LocalContentColor.current,
            )
        },
        trailingContent = {
            ContentSwap(targetState = selected, label = "mode_selection_mark") { isSelected ->
                Icon(
                    imageVector = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint =
                        when {
                            isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
                            enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                )
            }
        },
    )
}
