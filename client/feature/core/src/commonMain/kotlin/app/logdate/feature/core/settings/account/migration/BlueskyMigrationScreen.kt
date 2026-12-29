@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepProgress
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_migration_checking
import logdate.client.feature.core.generated.resources.bluesky_migration_close
import logdate.client.feature.core.generated.resources.bluesky_migration_code_required
import logdate.client.feature.core.generated.resources.bluesky_migration_error_confirmation
import logdate.client.feature.core.generated.resources.bluesky_migration_error_conflict
import logdate.client.feature.core.generated.resources.bluesky_migration_error_fields_required
import logdate.client.feature.core.generated.resources.bluesky_migration_error_generic
import logdate.client.feature.core.generated.resources.bluesky_migration_error_invalid_pds
import logdate.client.feature.core.generated.resources.bluesky_migration_error_not_found
import logdate.client.feature.core.generated.resources.bluesky_migration_error_passkey_cancelled
import logdate.client.feature.core.generated.resources.bluesky_migration_error_passkey_failed
import logdate.client.feature.core.generated.resources.bluesky_migration_error_passkey_unavailable
import logdate.client.feature.core.generated.resources.bluesky_migration_error_quota
import logdate.client.feature.core.generated.resources.bluesky_migration_error_signed_out
import logdate.client.feature.core.generated.resources.bluesky_migration_error_source_auth
import logdate.client.feature.core.generated.resources.bluesky_migration_error_title
import logdate.client.feature.core.generated.resources.bluesky_migration_error_unreachable
import logdate.client.feature.core.generated.resources.bluesky_migration_resume_body
import logdate.client.feature.core.generated.resources.bluesky_migration_resume_title
import logdate.client.feature.core.generated.resources.bluesky_migration_start_over
import logdate.client.feature.core.generated.resources.bluesky_migration_try_again
import logdate.client.feature.core.generated.resources.bluesky_migration_unavailable_body
import logdate.client.feature.core.generated.resources.bluesky_migration_unavailable_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Callbacks driving the 4-step Atmosphere account migration screen. */
data class BlueskyMigrationActions(
    val onClose: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onHandleChange: (String) -> Unit = {},
    val onIdentifierChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onSourcePdsUrlChange: (String) -> Unit = {},
    val onToggleAdvanced: () -> Unit = {},
    val onInspect: () -> Unit = {},
    val onSelectMode: (BlueskyMigrationMode) -> Unit = {},
    val onStage: () -> Unit = {},
    val onPlcTokenChange: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onCheckStatus: () -> Unit = {},
    val onStartOver: () -> Unit = {},
)

/** Guided 4-step flow for moving an Atmosphere account onto this LogDate server. */
@Composable
fun BlueskyMigrationScreen(
    onClose: () -> Unit,
    viewModel: BlueskyMigrationViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    DisposableEffect(viewModel) {
        onDispose { viewModel.cancelFlow() }
    }

    BlueskyMigrationContent(
        state = state,
        actions =
            BlueskyMigrationActions(
                onClose = {
                    viewModel.cancelFlow()
                    onClose()
                },
                onBack = viewModel::back,
                onHandleChange = viewModel::updateHandle,
                onIdentifierChange = viewModel::updateIdentifier,
                onPasswordChange = viewModel::updatePassword,
                onSourcePdsUrlChange = viewModel::updateSourcePdsUrl,
                onToggleAdvanced = viewModel::toggleAdvanced,
                onInspect = viewModel::inspectAccount,
                onSelectMode = viewModel::selectMode,
                onStage = viewModel::stageMigration,
                onPlcTokenChange = viewModel::updatePlcToken,
                onConfirm = viewModel::confirmDirectoryUpdate,
                onRetry = viewModel::retryFromFailure,
                onCheckStatus = viewModel::checkCompletionStatus,
                onStartOver = viewModel::startOver,
            ),
    )
}

@Composable
fun BlueskyMigrationContent(
    state: BlueskyMigrationUiState,
    actions: BlueskyMigrationActions,
) {
    ContentSwap(
        targetState = state,
        contentKey = { it::class },
        label = "bluesky_migration_step",
    ) { step ->
        when (step) {
            BlueskyMigrationUiState.Checking -> CheckingStep(actions.onClose)
            BlueskyMigrationUiState.Unavailable -> UnavailableStep(actions.onClose)
            is BlueskyMigrationUiState.SignIn -> SignInStep(step, actions)
            is BlueskyMigrationUiState.ReviewMode -> ReviewModeStep(step, actions)
            is BlueskyMigrationUiState.ConfirmDirectory -> ConfirmDirectoryStep(step, actions)
            is BlueskyMigrationUiState.Progress -> ProgressStep(step)
            is BlueskyMigrationUiState.Complete -> CompleteStep(step, actions)
            is BlueskyMigrationUiState.NeedsRestart -> NeedsRestartStep(step, actions)
            is BlueskyMigrationUiState.Failed -> FailedStep(step, actions)
        }
    }
}

@Composable
private fun CheckingStep(onClose: () -> Unit) {
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_checking),
        onBack = onClose,
        actions = {
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.bluesky_migration_close))
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(Spacing.xl), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.loadingDescription())
        }
    }
}

@Composable
private fun UnavailableStep(onClose: () -> Unit) {
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_unavailable_title),
        supportingText = stringResource(Res.string.bluesky_migration_unavailable_body),
        onBack = onClose,
        hero = { StepHeroIcon(Icons.Outlined.ErrorOutline, mark = StepMark(MaterialShapes.SoftBurst, StepMarkTone.Secondary)) },
        actions = {
            StepPrimaryButton(text = stringResource(Res.string.bluesky_migration_close), onClick = onClose)
        },
    )
}

@Composable
private fun NeedsRestartStep(
    state: BlueskyMigrationUiState.NeedsRestart,
    actions: BlueskyMigrationActions,
) {
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_resume_title),
        supportingText = stringResource(Res.string.bluesky_migration_resume_body, "@${state.status.handle}"),
        onBack = actions.onClose,
        progress = StepProgress(current = 4, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.CloudSync, mark = StepMark(MaterialShapes.Pentagon, StepMarkTone.Secondary)) },
        actions = {
            StepPrimaryButton(text = stringResource(Res.string.bluesky_migration_start_over), onClick = actions.onStartOver)
            TextButton(
                onClick = actions.onClose,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(Res.string.bluesky_migration_close))
            }
        },
    )
}

@Composable
private fun FailedStep(
    state: BlueskyMigrationUiState.Failed,
    actions: BlueskyMigrationActions,
) {
    StepScaffold(
        title = stringResource(Res.string.bluesky_migration_error_title),
        supportingText = migrationErrorMessage(state.error),
        onBack = actions.onClose,
        progress = StepProgress(current = 4, total = 4),
        hero = { StepHeroIcon(Icons.Outlined.ErrorOutline, mark = StepMark(MaterialShapes.SoftBurst, StepMarkTone.Secondary)) },
        actions = {
            StepPrimaryButton(text = stringResource(Res.string.bluesky_migration_try_again), onClick = actions.onRetry)
            OutlinedButton(
                onClick = actions.onStartOver,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(Res.string.bluesky_migration_start_over))
            }
        },
    ) {
        Presence(value = state.failureNote?.takeIf(String::isNotBlank)) { note ->
            InlineErrorBanner(message = note)
        }
    }
}

@Composable
internal fun InfoLine(
    icon: ImageVector,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun InlineErrorBanner(message: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun migrationErrorMessage(error: BlueskyMigrationError): String =
    stringResource(
        when (error) {
            BlueskyMigrationError.FIELDS_REQUIRED -> Res.string.bluesky_migration_error_fields_required
            BlueskyMigrationError.INVALID_SOURCE_PDS -> Res.string.bluesky_migration_error_invalid_pds
            BlueskyMigrationError.CODE_REQUIRED -> Res.string.bluesky_migration_code_required
            BlueskyMigrationError.UNAVAILABLE -> Res.string.bluesky_migration_unavailable_body
            BlueskyMigrationError.NOT_FOUND -> Res.string.bluesky_migration_error_not_found
            BlueskyMigrationError.SOURCE_AUTH_FAILED -> Res.string.bluesky_migration_error_source_auth
            BlueskyMigrationError.QUOTA_EXCEEDED -> Res.string.bluesky_migration_error_quota
            BlueskyMigrationError.CONFIRMATION_FAILED -> Res.string.bluesky_migration_error_confirmation
            BlueskyMigrationError.PASSKEY_CANCELLED -> Res.string.bluesky_migration_error_passkey_cancelled
            BlueskyMigrationError.PASSKEY_UNAVAILABLE -> Res.string.bluesky_migration_error_passkey_unavailable
            BlueskyMigrationError.PASSKEY_FAILED -> Res.string.bluesky_migration_error_passkey_failed
            BlueskyMigrationError.CONFLICT -> Res.string.bluesky_migration_error_conflict
            BlueskyMigrationError.SIGNED_OUT -> Res.string.bluesky_migration_error_signed_out
            BlueskyMigrationError.UNREACHABLE -> Res.string.bluesky_migration_error_unreachable
            BlueskyMigrationError.GENERIC -> Res.string.bluesky_migration_error_generic
        },
    )
