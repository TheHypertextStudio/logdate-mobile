@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.move

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.core.settings.ui.CheckedServer
import app.logdate.shared.config.DefaultLogDateConfigRepository
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.loadingDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.move_account_body
import logdate.client.feature.core.generated.resources.move_account_create
import logdate.client.feature.core.generated.resources.move_account_sign_in
import logdate.client.feature.core.generated.resources.move_account_title
import logdate.client.feature.core.generated.resources.move_account_username
import logdate.client.feature.core.generated.resources.move_choose_address_label
import logdate.client.feature.core.generated.resources.move_choose_address_placeholder
import logdate.client.feature.core.generated.resources.move_choose_body
import logdate.client.feature.core.generated.resources.move_choose_continue
import logdate.client.feature.core.generated.resources.move_choose_logdate_cloud
import logdate.client.feature.core.generated.resources.move_choose_title
import logdate.client.feature.core.generated.resources.move_problem_switch_failed
import logdate.client.feature.core.generated.resources.move_review_continue
import logdate.client.feature.core.generated.resources.move_review_drafts
import logdate.client.feature.core.generated.resources.move_review_entries
import logdate.client.feature.core.generated.resources.move_review_identity_preserved
import logdate.client.feature.core.generated.resources.move_review_identity_separate
import logdate.client.feature.core.generated.resources.move_review_journals
import logdate.client.feature.core.generated.resources.move_review_media
import logdate.client.feature.core.generated.resources.move_review_passkey
import logdate.client.feature.core.generated.resources.move_review_recovery_phrase
import logdate.client.feature.core.generated.resources.move_review_remote_only
import logdate.client.feature.core.generated.resources.move_review_source_copy
import logdate.client.feature.core.generated.resources.move_review_title
import logdate.client.feature.core.generated.resources.move_review_what_changes
import logdate.client.feature.core.generated.resources.move_review_what_moves
import logdate.client.feature.core.generated.resources.move_uploading_body
import logdate.client.feature.core.generated.resources.move_uploading_close
import logdate.client.feature.core.generated.resources.move_uploading_progress
import logdate.client.feature.core.generated.resources.move_uploading_starting
import logdate.client.feature.core.generated.resources.move_uploading_title
import logdate.client.feature.core.generated.resources.sign_in_methods_detail_pair
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Moves the signed-in account to another server, one step at a time. */
@Composable
fun MoveServerScreen(
    onClose: () -> Unit,
    viewModel: MoveServerViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        if (state == MoveServerUiState.Closed) onClose()
    }

    MoveServerContent(
        state = state,
        onClose = onClose,
        onAddressChange = viewModel::setAddress,
        onCheckServer = viewModel::checkServer,
        onBack = viewModel::back,
        onContinueToAccount = viewModel::continueToAccount,
        onCreateAccount = viewModel::createAccount,
        onSignInInstead = viewModel::signInInstead,
        onDeleteSource = viewModel::deleteSource,
        onSignInToSourceAndDelete = viewModel::signInToSourceAndDelete,
        onKeepSource = viewModel::keepSource,
    )
}

@Composable
fun MoveServerContent(
    state: MoveServerUiState,
    onClose: () -> Unit,
    onAddressChange: (String) -> Unit,
    onCheckServer: () -> Unit,
    onBack: () -> Unit,
    onContinueToAccount: () -> Unit,
    onCreateAccount: (String) -> Unit,
    onSignInInstead: () -> Unit,
    onDeleteSource: () -> Unit,
    onSignInToSourceAndDelete: () -> Unit,
    onKeepSource: () -> Unit,
) {
    ContentSwap(
        targetState = state,
        contentKey = { if (it == MoveServerUiState.Closed) MoveServerUiState.Loading::class else it::class },
        label = "move_server_step",
    ) { step ->
        when (step) {
            MoveServerUiState.Loading, MoveServerUiState.Closed -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.loadingDescription())
                }
            }

            is MoveServerUiState.ChooseServer -> {
                ChooseServerStep(step, onClose, onAddressChange, onCheckServer)
            }

            is MoveServerUiState.Review -> {
                ReviewStep(step, onBack, onContinueToAccount)
            }

            is MoveServerUiState.CreateAccount -> {
                CreateAccountStep(step, onBack, onCreateAccount, onSignInInstead)
            }

            is MoveServerUiState.Uploading -> {
                UploadingStep(step, onClose)
            }

            is MoveServerUiState.Finished -> {
                FinishedStep(step, onDeleteSource, onSignInToSourceAndDelete, onKeepSource)
            }
        }
    }
}

@Composable
private fun ChooseServerStep(
    state: MoveServerUiState.ChooseServer,
    onClose: () -> Unit,
    onAddressChange: (String) -> Unit,
    onCheckServer: () -> Unit,
) {
    val canUseCloud = state.source.origin != DefaultLogDateConfigRepository.DEFAULT_BACKEND_URL
    StepScaffold(
        title = stringResource(Res.string.move_choose_title),
        onBack = onClose,
        supportingText = stringResource(Res.string.move_choose_body, state.source.name),
        hero = { StepHeroIcon(Icons.Rounded.Dns, mark = StepMark(MaterialShapes.Pentagon, StepMarkTone.Secondary)) },
        actions = {
            StepPrimaryButton(
                text = stringResource(Res.string.move_choose_continue),
                onClick = onCheckServer,
                busy = state.isChecking,
                enabled = state.address.isNotBlank(),
            )
            Presence(visible = canUseCloud) {
                OutlinedButton(
                    onClick = {
                        onAddressChange(DefaultLogDateConfigRepository.DEFAULT_BACKEND_URL)
                        onCheckServer()
                    },
                    enabled = !state.isChecking,
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.move_choose_logdate_cloud)) }
            }
        },
    ) {
        FilledTextField(
            value = state.address,
            onValueChange = onAddressChange,
            label = { Text(stringResource(Res.string.move_choose_address_label)) },
            placeholder = { Text(stringResource(Res.string.move_choose_address_placeholder)) },
            singleLine = true,
            isError = state.problem != null,
            supportingText = state.problem?.let { { Text(chooseProblemMessage(it)) } },
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
            keyboardActions = KeyboardActions(onGo = { onCheckServer() }),
            enabled = !state.isChecking,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReviewStep(
    state: MoveServerUiState.Review,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val destination = state.destination.name()
    StepScaffold(
        title = stringResource(Res.string.move_review_title, destination),
        onBack = onBack.takeUnless { state.isWorking },
        hero = { StepHeroIcon(Icons.Rounded.CloudSync, mark = StepMark(MaterialShapes.Puffy)) },
        actions = {
            StepPrimaryButton(text = stringResource(Res.string.move_review_continue), onClick = onContinue, busy = state.isWorking)
        },
    ) {
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            Presence(value = state.problem) {
                Text(
                    text = stringResource(Res.string.move_problem_switch_failed, destination, state.source.name),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            SettingsSummaryCard(title = stringResource(Res.string.move_review_what_moves)) {
                Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                    SettingsFactRow(
                        icon = Icons.Rounded.Description,
                        text =
                            stringResource(
                                Res.string.sign_in_methods_detail_pair,
                                pluralStringResource(Res.plurals.move_review_entries, state.survey.entries, state.survey.entries),
                                pluralStringResource(Res.plurals.move_review_journals, state.survey.journals, state.survey.journals),
                            ),
                    )
                    Presence(visible = state.survey.media > 0) {
                        SettingsFactRow(
                            icon = Icons.Rounded.PhotoLibrary,
                            text = pluralStringResource(Res.plurals.move_review_media, state.survey.media, state.survey.media),
                        )
                    }
                    Presence(visible = state.survey.drafts > 0) {
                        SettingsFactRow(
                            icon = Icons.Rounded.EditNote,
                            text = pluralStringResource(Res.plurals.move_review_drafts, state.survey.drafts, state.survey.drafts),
                        )
                    }
                }
            }
            SettingsSummaryCard(title = stringResource(Res.string.move_review_what_changes)) {
                Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
                    ContentSwap(
                        targetState = state.migrationPlan.strategy,
                        label = "move_review_identity_strategy",
                    ) { strategy ->
                        SettingsFactRow(
                            icon = Icons.Rounded.Badge,
                            text =
                                stringResource(
                                    if (strategy == ServerMoveStrategy.PRESERVE_DID) {
                                        Res.string.move_review_identity_preserved
                                    } else {
                                        Res.string.move_review_identity_separate
                                    },
                                ),
                        )
                    }
                    SettingsFactRow(icon = Icons.Rounded.Key, text = stringResource(Res.string.move_review_passkey, destination))
                    SettingsFactRow(icon = Icons.Rounded.Password, text = stringResource(Res.string.move_review_recovery_phrase))
                    SettingsFactRow(
                        icon = Icons.Rounded.CloudQueue,
                        text = stringResource(Res.string.move_review_source_copy, state.source.name),
                    )
                }
            }
            Presence(visible = state.survey.remoteOnlyMedia > 0) {
                Text(
                    text =
                        pluralStringResource(
                            Res.plurals.move_review_remote_only,
                            state.survey.remoteOnlyMedia,
                            state.survey.remoteOnlyMedia,
                            state.source.name,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun CreateAccountStep(
    state: MoveServerUiState.CreateAccount,
    onBack: () -> Unit,
    onCreate: (String) -> Unit,
    onSignInInstead: () -> Unit,
) {
    val destination = state.destination.name()
    var username by remember(state.destination.origin) { mutableStateOf(state.username) }
    StepScaffold(
        title = stringResource(Res.string.move_account_title, destination),
        onBack = onBack.takeUnless { state.isWorking },
        supportingText = stringResource(Res.string.move_account_body, destination),
        hero = { StepHeroIcon(Icons.Rounded.PersonAdd) },
        actions = {
            StepPrimaryButton(
                text = stringResource(Res.string.move_account_create),
                onClick = { onCreate(username) },
                busy = state.isWorking,
                enabled = username.isNotBlank(),
            )
            TextButton(
                onClick = onSignInInstead,
                enabled = !state.isWorking,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(Res.string.move_account_sign_in))
            }
        },
    ) {
        FilledTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(stringResource(Res.string.move_account_username)) },
            singleLine = true,
            isError = state.problem != null,
            supportingText = state.problem?.let { { Text(accountProblemMessage(it, destination)) } },
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { if (username.isNotBlank()) onCreate(username) }),
            enabled = !state.isWorking,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun UploadingStep(
    state: MoveServerUiState.Uploading,
    onClose: () -> Unit,
) {
    val progress = state.progress
    val total = state.record.uploadTotal
    val done = if (progress == null) 0 else (total - progress.remaining).coerceIn(0, total)
    StepScaffold(
        title = stringResource(Res.string.move_uploading_title, state.record.to.name),
        onBack = null,
        supportingText = stringResource(Res.string.move_uploading_body),
        hero = { StepHeroIcon(Icons.Rounded.CloudSync) },
        actions = {
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.move_uploading_close))
            }
        },
    ) {
        ContentSwap(targetState = progress == null || total == 0, label = "move_upload_progress") { starting ->
            if (starting) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.move_uploading_starting), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    LinearWavyProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.move_uploading_progress, done, total), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private fun CheckedServer.name(): String = MoveEndpoint(origin, descriptor).name
