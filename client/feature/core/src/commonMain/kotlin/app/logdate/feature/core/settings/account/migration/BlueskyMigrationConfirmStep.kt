@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.headingText
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepProgress
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_migration_change_handle
import logdate.client.feature.core.generated.resources.bluesky_migration_change_passkey
import logdate.client.feature.core.generated.resources.bluesky_migration_change_recovery_key
import logdate.client.feature.core.generated.resources.bluesky_migration_changes_title
import logdate.client.feature.core.generated.resources.bluesky_migration_code_hint
import logdate.client.feature.core.generated.resources.bluesky_migration_code_label
import logdate.client.feature.core.generated.resources.bluesky_migration_code_placeholder
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_body
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_cta
import logdate.client.feature.core.generated.resources.bluesky_migration_confirm_title
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_activating
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_complete
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_staging
import logdate.client.feature.core.generated.resources.bluesky_migration_phase_updating
import logdate.client.feature.core.generated.resources.bluesky_migration_progress_body
import logdate.client.feature.core.generated.resources.bluesky_migration_progress_title
import logdate.client.feature.core.generated.resources.bluesky_migration_route_description
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ConfirmDirectoryStep(
    state: BlueskyMigrationUiState.ConfirmDirectory,
    actions: BlueskyMigrationActions,
) {
    val destination = state.destinationHost
    val routeDescription =
        stringResource(Res.string.bluesky_migration_route_description, "@${state.staged.handle}", state.sourceHost, destination)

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
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
            Presence(value = state.error) { error ->
                InlineErrorBanner(message = migrationErrorMessage(error))
            }

            Presence(visible = destination.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = routeDescription },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // Handles and DNS hosts are left-to-right identifiers even inside RTL layouts.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = "@${state.staged.handle}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = state.sourceHost,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = destination,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            FilledTextField(
                value = state.plcToken,
                onValueChange = actions.onPlcTokenChange,
                label = { Text(stringResource(Res.string.bluesky_migration_code_label)) },
                placeholder = { Text(stringResource(Res.string.bluesky_migration_code_placeholder)) },
                supportingText = { Text(stringResource(Res.string.bluesky_migration_code_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.5.sp),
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

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.md),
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
                        icon = Icons.Outlined.Shield,
                        text = stringResource(Res.string.bluesky_migration_change_recovery_key),
                    )
                    ExplanationRow(
                        icon = Icons.Outlined.VerifiedUser,
                        text = stringResource(Res.string.bluesky_migration_change_passkey),
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing.lg))
        }
    }
}

@Composable
internal fun ProgressStep(state: BlueskyMigrationUiState.Progress) {
    val activeOrder = state.currentStep.order
    val fraction = ((activeOrder + 1).coerceAtMost(4)).toFloat() / 4f
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_progress_title),
        supportingText = stringResource(Res.string.bluesky_migration_progress_body),
        onBack = null,
        progress = StepProgress(current = 4, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.VerifiedUser, mark = StepMark(MaterialShapes.Puffy)) },
        actions = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = "@${state.handle}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    PhaseRow(
                        label = stringResource(Res.string.bluesky_migration_phase_staging),
                        phase = BlueskyMigrationProgressStep.STAGING,
                        activePhase = state.currentStep,
                    )
                    PhaseRow(
                        label = stringResource(Res.string.bluesky_migration_phase_updating),
                        phase = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
                        activePhase = state.currentStep,
                    )
                    PhaseRow(
                        label = stringResource(Res.string.bluesky_migration_phase_activating),
                        phase = BlueskyMigrationProgressStep.ACTIVATING,
                        activePhase = state.currentStep,
                    )
                    PhaseRow(
                        label = stringResource(Res.string.bluesky_migration_phase_complete),
                        phase = BlueskyMigrationProgressStep.COMPLETE,
                        activePhase = state.currentStep,
                    )
                }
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
            tint = MaterialTheme.colorScheme.primary,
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

@Composable
private fun PhaseRow(
    label: String,
    phase: BlueskyMigrationProgressStep,
    activePhase: BlueskyMigrationProgressStep,
) {
    val phaseState =
        when {
            phase.order < activePhase.order -> PhaseVisualState.DONE
            phase.order == activePhase.order -> PhaseVisualState.ACTIVE
            else -> PhaseVisualState.PENDING
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        ContentSwap(targetState = phaseState, label = "phase_icon_${phase.name}") { visual ->
            when (visual) {
                PhaseVisualState.DONE -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                PhaseVisualState.ACTIVE -> {
                    LoadingIndicator(modifier = Modifier.size(20.dp).loadingDescription())
                }

                PhaseVisualState.PENDING -> {
                    Icon(
                        imageVector = Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (phaseState == PhaseVisualState.PENDING) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

private enum class PhaseVisualState { DONE, ACTIVE, PENDING }
