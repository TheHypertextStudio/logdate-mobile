@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.core.settings.account.move

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.feature.core.settings.ui.ServerProblem
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.move_done_blocked_media
import logdate.client.feature.core.generated.resources.move_done_blocked_uploads
import logdate.client.feature.core.generated.resources.move_done_body
import logdate.client.feature.core.generated.resources.move_done_close
import logdate.client.feature.core.generated.resources.move_done_confirm_message
import logdate.client.feature.core.generated.resources.move_done_confirm_title
import logdate.client.feature.core.generated.resources.move_done_delete
import logdate.client.feature.core.generated.resources.move_done_delete_body
import logdate.client.feature.core.generated.resources.move_done_failed
import logdate.client.feature.core.generated.resources.move_done_failed_offline
import logdate.client.feature.core.generated.resources.move_done_keep
import logdate.client.feature.core.generated.resources.move_done_needs_sign_in
import logdate.client.feature.core.generated.resources.move_done_sign_in_and_delete
import logdate.client.feature.core.generated.resources.move_done_title
import logdate.client.feature.core.generated.resources.move_problem_account_server
import logdate.client.feature.core.generated.resources.move_problem_invalid_address
import logdate.client.feature.core.generated.resources.move_problem_invalid_username
import logdate.client.feature.core.generated.resources.move_problem_not_logdate
import logdate.client.feature.core.generated.resources.move_problem_offline
import logdate.client.feature.core.generated.resources.move_problem_out_of_date
import logdate.client.feature.core.generated.resources.move_problem_passkey
import logdate.client.feature.core.generated.resources.move_problem_passkeys_unavailable
import logdate.client.feature.core.generated.resources.move_problem_same_server
import logdate.client.feature.core.generated.resources.move_problem_unreachable
import logdate.client.feature.core.generated.resources.move_problem_username_taken
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun FinishedStep(
    state: MoveServerUiState.Finished,
    onDelete: () -> Unit,
    onSignInAndDelete: () -> Unit,
    onKeep: () -> Unit,
) {
    val source = state.record.from.name
    val destination = state.record.to.name
    val cleanup = state.cleanup
    var confirming by remember { mutableStateOf<(() -> Unit)?>(null) }
    confirming?.let { delete ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(Res.string.move_done_confirm_title, source), modifier = Modifier.headingText()) },
            text = { Text(stringResource(Res.string.move_done_confirm_message, source, destination)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = null
                        delete()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.move_done_delete, source), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirming = null },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(UiRes.string.common_cancel)) }
            },
        )
    }
    StepScaffold(
        title = stringResource(Res.string.move_done_title, destination),
        onBack = null,
        supportingText = stringResource(Res.string.move_done_body, destination),
        hero = { StepHeroIcon(Icons.Rounded.CloudDone) },
        actions = {
            ContentSwap(
                targetState = cleanup,
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
                contentKey = {
                    when (it) {
                        is Cleanup.Blocked -> FinishedActions.CLOSE
                        Cleanup.NeedsSignIn -> FinishedActions.SIGN_IN_AND_DELETE
                        else -> FinishedActions.DELETE
                    }
                },
                label = "move_finished_actions",
            ) { shownCleanup ->
                when (shownCleanup) {
                    is Cleanup.Blocked -> {
                        StepPrimaryButton(stringResource(Res.string.move_done_close), onClick = onKeep, busy = false)
                    }

                    Cleanup.NeedsSignIn -> {
                        FinishedActionColumn {
                            StepPrimaryButton(
                                stringResource(Res.string.move_done_sign_in_and_delete),
                                onClick = { confirming = onSignInAndDelete },
                                busy = false,
                            )
                            TextButton(
                                onClick = onKeep,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.move_done_keep)) }
                        }
                    }

                    else -> {
                        FinishedActionColumn {
                            StepPrimaryButton(
                                text = stringResource(Res.string.move_done_delete, source),
                                onClick = { confirming = onDelete },
                                busy = shownCleanup == Cleanup.Deleting,
                            )
                            TextButton(
                                onClick = onKeep,
                                enabled = shownCleanup != Cleanup.Deleting,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(Res.string.move_done_keep)) }
                        }
                    }
                }
            }
        },
    ) {
        val (message, isError) =
            when (cleanup) {
                Cleanup.Offered, Cleanup.Deleting -> {
                    stringResource(Res.string.move_done_delete_body, destination, source) to false
                }

                Cleanup.NeedsSignIn -> {
                    stringResource(Res.string.move_done_needs_sign_in, source) to false
                }

                is Cleanup.Failed -> {
                    stringResource(if (cleanup.offline) Res.string.move_done_failed_offline else Res.string.move_done_failed, source) to
                        true
                }

                is Cleanup.Blocked -> {
                    when (cleanup.reason) {
                        CleanupBlock.MEDIA_ONLY_ON_OLD_SERVER -> {
                            pluralStringResource(
                                Res.plurals.move_done_blocked_media,
                                state.record.remoteOnlyMedia,
                                state.record.remoteOnlyMedia,
                                source,
                            )
                        }

                        CleanupBlock.UPLOADS_FAILED -> {
                            stringResource(Res.string.move_done_blocked_uploads, destination, source)
                        }
                    } to false
                }
            }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private enum class FinishedActions { CLOSE, SIGN_IN_AND_DELETE, DELETE }

@Composable
private fun FinishedActionColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

@Composable
internal fun chooseProblemMessage(problem: ChooseProblem): String =
    stringResource(
        when (problem) {
            ChooseProblem.SameAsCurrent -> {
                Res.string.move_problem_same_server
            }

            is ChooseProblem.Server -> {
                when (problem.problem) {
                    ServerProblem.INVALID_ADDRESS -> Res.string.move_problem_invalid_address
                    ServerProblem.UNREACHABLE -> Res.string.move_problem_unreachable
                    ServerProblem.NOT_LOGDATE -> Res.string.move_problem_not_logdate
                    ServerProblem.OUT_OF_DATE -> Res.string.move_problem_out_of_date
                    ServerProblem.PASSKEYS_UNAVAILABLE_HERE -> Res.string.move_problem_passkeys_unavailable
                }
            }
        },
    )

@Composable
internal fun accountProblemMessage(
    problem: AccountProblem,
    destination: String,
): String =
    when (problem) {
        AccountProblem.USERNAME_TAKEN -> stringResource(Res.string.move_problem_username_taken, destination)
        AccountProblem.INVALID_USERNAME -> stringResource(Res.string.move_problem_invalid_username)
        AccountProblem.OFFLINE -> stringResource(Res.string.move_problem_offline, destination)
        AccountProblem.PASSKEY_FAILED -> stringResource(Res.string.move_problem_passkey)
        AccountProblem.SERVER -> stringResource(Res.string.move_problem_account_server, destination)
    }
