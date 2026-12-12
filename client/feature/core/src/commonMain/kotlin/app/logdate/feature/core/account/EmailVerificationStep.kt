@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import app.logdate.client.permissions.EmailVerificationOutcome
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepScaffoldDefaults
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.email_verification_body
import logdate.client.feature.core.generated.resources.email_verification_cancelled_body
import logdate.client.feature.core.generated.resources.email_verification_conflict_body
import logdate.client.feature.core.generated.resources.email_verification_conflict_title
import logdate.client.feature.core.generated.resources.email_verification_continue_button
import logdate.client.feature.core.generated.resources.email_verification_failed_body
import logdate.client.feature.core.generated.resources.email_verification_failed_title
import logdate.client.feature.core.generated.resources.email_verification_in_progress
import logdate.client.feature.core.generated.resources.email_verification_no_credential_body
import logdate.client.feature.core.generated.resources.email_verification_skip_button
import logdate.client.feature.core.generated.resources.email_verification_success_body
import logdate.client.feature.core.generated.resources.email_verification_success_title
import logdate.client.feature.core.generated.resources.email_verification_title
import logdate.client.feature.core.generated.resources.email_verification_verify_button
import org.jetbrains.compose.resources.stringResource

/**
 * Onboarding sub-step rendered after PasskeyCreation. Drives the Android
 * Digital Credentials flow via the view-model and surfaces every
 * [EmailVerificationOutcome] variant inline.
 */
@Composable
fun EmailVerificationStep(
    isVerifying: Boolean,
    outcome: EmailVerificationOutcome?,
    onVerifyClick: () -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = StepScaffoldDefaults.ContentMaxWidth).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
        ) {
            // The extra space below the mark is padding, not a Spacer: PresenceArrangement shortens the gap before a
            // child thinner than the gap, as it would for one still entering.
            StepHeroIcon(
                if (outcome is EmailVerificationOutcome.Success) Icons.Rounded.CheckCircle else Icons.Rounded.MailOutline,
                modifier = Modifier.padding(bottom = Spacing.md + Spacing.sm),
            )

            Text(
                text = headlineFor(outcome),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
            )

            Text(
                text = bodyFor(outcome),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(Spacing.lg))

            val mode =
                when {
                    isVerifying -> EmailVerificationMode.Verifying
                    outcome is EmailVerificationOutcome.Success -> EmailVerificationMode.Verified
                    else -> EmailVerificationMode.Pending
                }
            ContentSwap(
                targetState = mode,
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
                label = "EmailVerificationActions",
            ) { shown ->
                when (shown) {
                    EmailVerificationMode.Verifying -> {
                        EmailVerificationActions {
                            LoadingIndicator()
                            Text(
                                text = stringResource(Res.string.email_verification_in_progress),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    EmailVerificationMode.Verified -> {
                        EmailVerificationActions {
                            Button(
                                onClick = onContinue,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(Res.string.email_verification_continue_button))
                            }
                        }
                    }

                    EmailVerificationMode.Pending -> {
                        EmailVerificationActions {
                            Button(
                                onClick = onVerifyClick,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(Res.string.email_verification_verify_button))
                            }
                            OutlinedButton(
                                onClick = onSkip,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(Res.string.email_verification_skip_button))
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class EmailVerificationMode { Verifying, Verified, Pending }

@Composable
private fun EmailVerificationActions(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
}

@Composable
private fun headlineFor(outcome: EmailVerificationOutcome?): String =
    when (outcome) {
        is EmailVerificationOutcome.Success -> stringResource(Res.string.email_verification_success_title)
        is EmailVerificationOutcome.Conflict -> stringResource(Res.string.email_verification_conflict_title)
        is EmailVerificationOutcome.Failed -> stringResource(Res.string.email_verification_failed_title)
        else -> stringResource(Res.string.email_verification_title)
    }

@Composable
private fun bodyFor(outcome: EmailVerificationOutcome?): String =
    when (outcome) {
        is EmailVerificationOutcome.Success -> {
            stringResource(Res.string.email_verification_success_body, outcome.email)
        }

        is EmailVerificationOutcome.Conflict -> {
            stringResource(Res.string.email_verification_conflict_body)
        }

        is EmailVerificationOutcome.Failed -> {
            stringResource(Res.string.email_verification_failed_body, outcome.reason)
        }

        EmailVerificationOutcome.UserCancelled -> {
            stringResource(Res.string.email_verification_cancelled_body)
        }

        EmailVerificationOutcome.NoCredentialAvailable -> {
            stringResource(
                Res.string.email_verification_no_credential_body,
            )
        }

        EmailVerificationOutcome.Unsupported, null -> {
            stringResource(Res.string.email_verification_body)
        }
    }
