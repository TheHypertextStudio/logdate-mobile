@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.logdate.client.repository.account.BlueskySignInState
import app.logdate.client.sync.SyncStatus
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffold
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.bluesky_confirm_passkey
import logdate.client.feature.core.generated.resources.bluesky_consent_action
import logdate.client.feature.core.generated.resources.bluesky_continue
import logdate.client.feature.core.generated.resources.bluesky_handle
import logdate.client.feature.core.generated.resources.bluesky_handle_hint
import logdate.client.feature.core.generated.resources.bluesky_restart
import org.jetbrains.compose.resources.stringResource

@Composable
fun BlueskySignInContent(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
    accountSetupContent: @Composable () -> Unit,
    onHandleChange: (String) -> Unit,
    onStart: () -> Unit,
    onConfirm: () -> Unit,
    onAdopt: () -> Unit,
    onRestart: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    syncStatus: SyncStatus? = null,
) {
    ContentSwap(
        targetState = ui to stage,
        contentKey = { (u, s) -> blueskyScreen(u, s) },
        label = "BlueskySignInScreen",
    ) { (u, s) ->
        when (blueskyScreen(u, s)) {
            BlueskyScreen.AccountSetup -> {
                accountSetupContent()
            }

            BlueskyScreen.InitialSync -> {
                InitialSyncProgressScreen(u.initialSync, syncStatus, modifier)
            }

            BlueskyScreen.SignIn -> {
                BlueskySignInStep(
                    ui = u,
                    stage = s,
                    onHandleChange = onHandleChange,
                    onStart = onStart,
                    onConfirm = onConfirm,
                    onAdopt = onAdopt,
                    onRestart = onRestart,
                    onCancel = onCancel,
                    modifier = modifier,
                )
            }
        }
    }
}

private enum class BlueskyScreen { AccountSetup, InitialSync, SignIn }

private fun blueskyScreen(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
): BlueskyScreen =
    when {
        stage is BlueskySignInState.AccountDetails || ui.creatingAccount -> {
            BlueskyScreen.AccountSetup
        }

        stage is BlueskySignInState.Complete && ui.initialSync != InitialSyncStatus.NotStarted -> {
            BlueskyScreen.InitialSync
        }

        else -> {
            BlueskyScreen.SignIn
        }
    }

@Composable
private fun BlueskySignInStep(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
    onHandleChange: (String) -> Unit,
    onStart: () -> Unit,
    onConfirm: () -> Unit,
    onAdopt: () -> Unit,
    onRestart: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StepScaffold(
        title = stringResource(blueskyTitle(ui, stage)),
        supportingText = blueskyDescription(ui, stage)?.let { stringResource(it) },
        onBack = onCancel,
        hero = { StepHeroIcon(Icons.Rounded.Cloud, mark = StepMark(MaterialShapes.Puffy)) },
        modifier = modifier.testTag("bluesky_screen"),
        actions = { BlueskyActions(ui, stage, onStart, onConfirm, onAdopt, onRestart) },
    ) {
        val failure = (stage as? BlueskySignInState.Failed)?.reason ?: ui.failure
        Presence(value = failure?.let { it to stage }) { (f, s) ->
            Text(
                stringResource(blueskyFailure(f, s)),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        BlueskyFields(ui, stage, onHandleChange, onStart)
    }
}

@Composable
private fun BlueskyFields(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
    onHandleChange: (String) -> Unit,
    onStart: () -> Unit,
) {
    ContentSwap(
        targetState = ui to stage,
        contentKey = { (u, s) -> blueskyField(u, s) },
        label = "BlueskyFields",
    ) { (u, s) ->
        when (blueskyField(u, s)) {
            BlueskyField.Loading -> {
                LoadingIndicator(Modifier.loadingDescription())
            }

            BlueskyField.Handle -> {
                FilledTextField(
                    value = u.handle,
                    onValueChange = onHandleChange,
                    singleLine = true,
                    enabled = !u.busy,
                    label = { Text(stringResource(Res.string.bluesky_handle)) },
                    supportingText = { Text(stringResource(Res.string.bluesky_handle_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (u.handle.isNotBlank() && !u.busy) onStart() }),
                    modifier = Modifier.fillMaxWidth().testTag("bluesky_handle"),
                )
            }

            BlueskyField.None -> {}
        }
    }
}

private enum class BlueskyField { Loading, Handle, None }

private fun blueskyField(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
): BlueskyField =
    when {
        !ui.availabilityResolved || stage is BlueskySignInState.Working || stage is BlueskySignInState.Complete -> {
            BlueskyField.Loading
        }

        !ui.available -> {
            BlueskyField.None
        }

        stage == BlueskySignInState.Idle || stage is BlueskySignInState.Failed -> {
            BlueskyField.Handle
        }

        else -> {
            BlueskyField.None
        }
    }

@Composable
private fun BlueskyActions(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
    onStart: () -> Unit,
    onConfirm: () -> Unit,
    onAdopt: () -> Unit,
    onRestart: () -> Unit,
) {
    ContentSwap(
        targetState = ui to stage,
        contentKey = { (u, s) -> blueskyAction(u, s) },
        label = "BlueskyActions",
    ) { (u, s) ->
        when (blueskyAction(u, s)) {
            BlueskyAction.Start -> {
                StepPrimaryButton(
                    stringResource(Res.string.bluesky_continue),
                    onStart,
                    busy = u.busy,
                    enabled = u.handle.isNotBlank(),
                    modifier = Modifier.testTag("bluesky_start"),
                )
            }

            BlueskyAction.Confirm -> {
                StepPrimaryButton(
                    stringResource(Res.string.bluesky_confirm_passkey),
                    onConfirm,
                    busy = u.busy,
                    modifier = Modifier.testTag("bluesky_confirm"),
                )
            }

            BlueskyAction.Adopt -> {
                StepPrimaryButton(stringResource(Res.string.bluesky_consent_action), onAdopt, busy = u.busy)
            }

            BlueskyAction.Restart -> {
                BlueskyRestart(onRestart)
            }

            BlueskyAction.None -> {}
        }
    }
}

private enum class BlueskyAction { Start, Confirm, Adopt, Restart, None }

private fun blueskyAction(
    ui: BlueskySignInUiState,
    stage: BlueskySignInState,
): BlueskyAction =
    when {
        !ui.availabilityResolved || !ui.available -> {
            BlueskyAction.None
        }

        stage == BlueskySignInState.Idle || stage is BlueskySignInState.Failed -> {
            BlueskyAction.Start
        }

        stage == BlueskySignInState.ConfirmPasskey -> {
            BlueskyAction.Confirm
        }

        stage is BlueskySignInState.LocalDataConsent -> {
            if (!stage.requiresNewSignIn) BlueskyAction.Adopt else BlueskyAction.Restart
        }

        stage is BlueskySignInState.DeviceApproval || stage == BlueskySignInState.AwaitingBrowser -> {
            BlueskyAction.Restart
        }

        else -> {
            BlueskyAction.None
        }
    }

@Composable
private fun BlueskyRestart(onRestart: () -> Unit) {
    TextButton(
        onClick = onRestart,
        modifier = Modifier.testTag("bluesky_restart"),
        shapes = ButtonDefaults.shapes(),
    ) { Text(stringResource(Res.string.bluesky_restart)) }
}
