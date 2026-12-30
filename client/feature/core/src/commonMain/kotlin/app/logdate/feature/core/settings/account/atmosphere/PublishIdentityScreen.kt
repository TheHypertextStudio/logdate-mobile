@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.repository.account.PublicationReviewPrompt
import app.logdate.client.repository.account.PublicationState
import app.logdate.ui.common.SettingsDefaults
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
import logdate.client.feature.core.generated.resources.atmosphere_feedback_action_failed
import logdate.client.feature.core.generated.resources.atmosphere_feedback_passkey_failed
import logdate.client.feature.core.generated.resources.atmosphere_feedback_publication_failed
import logdate.client.feature.core.generated.resources.publish_identity_becomes_public_body
import logdate.client.feature.core.generated.resources.publish_identity_becomes_public_title
import logdate.client.feature.core.generated.resources.publish_identity_confirm_action
import logdate.client.feature.core.generated.resources.publish_identity_done_action
import logdate.client.feature.core.generated.resources.publish_identity_pending_body
import logdate.client.feature.core.generated.resources.publish_identity_pending_title
import logdate.client.feature.core.generated.resources.publish_identity_previous_handles_title
import logdate.client.feature.core.generated.resources.publish_identity_private_body
import logdate.client.feature.core.generated.resources.publish_identity_private_title
import logdate.client.feature.core.generated.resources.publish_identity_public_body
import logdate.client.feature.core.generated.resources.publish_identity_public_title
import logdate.client.feature.core.generated.resources.publish_identity_review_loading
import logdate.client.feature.core.generated.resources.publish_identity_title
import logdate.client.feature.core.generated.resources.publish_identity_unavailable_body
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Full-stage step for opting in to public `did:plc` identity publishing. */
@Composable
fun PublishIdentityScreen(
    onBack: () -> Unit,
    viewModel: AtmosphereIdentityViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.hasLoaded, state.publication, state.pendingPublicationReview, state.activeAction) {
        val loaded = state.publication as? PublicationSectionState.Loaded
        val needsReview = loaded?.state == PublicationState.PRIVATE || loaded?.state == PublicationState.NEEDS_ATTENTION
        if (state.hasLoaded && needsReview && state.pendingPublicationReview == null && state.activeAction == AtmosphereAction.Idle) {
            viewModel.actions(onBack).onBeginPublicationReview()
        }
    }

    val actions = viewModel.actions(onBack)
    PublishIdentityContent(
        state = state,
        onBack = onBack,
        onConfirm = actions.onConfirmPublication,
        onRetry = actions.onBeginPublicationReview,
    )
}

/** Stateless presentation of the full-stage identity publishing flow. */
@Composable
fun PublishIdentityContent(
    state: AtmosphereIdentityUiState,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaded = state.publication as? PublicationSectionState.Loaded
    val isPublic = loaded?.state == PublicationState.PUBLIC
    val isPending = loaded?.state == PublicationState.PENDING
    val isFinished = isPublic || isPending
    val reviewPrompt = state.pendingPublicationReview
    val handle = reviewPrompt?.username ?: loaded?.username
    val isBusy =
        state.activeAction == AtmosphereAction.Loading ||
            state.activeAction == AtmosphereAction.ReviewingPublication ||
            state.activeAction == AtmosphereAction.ConfirmingPublication

    val title =
        stringResource(
            when {
                isPublic -> Res.string.publish_identity_public_title
                isPending -> Res.string.publish_identity_pending_title
                else -> Res.string.publish_identity_title
            },
        )
    val supporting =
        when {
            isPublic -> {
                stringResource(Res.string.publish_identity_public_body, formattedHandle(loaded.username))
            }

            isPending -> {
                stringResource(Res.string.publish_identity_pending_body, formattedHandle(loaded.username))
            }

            state.hasLoaded && loaded == null && reviewPrompt == null -> {
                stringResource(Res.string.publish_identity_unavailable_body)
            }

            handle != null -> {
                formattedHandle(handle)
            }

            else -> {
                null
            }
        }

    StepScaffold(
        title = title,
        supportingText = supporting,
        onBack = onBack,
        headerAlignment = Alignment.CenterHorizontally,
        hero = {
            StepHeroIcon(
                icon = if (isFinished) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                mark = StepMark(MaterialShapes.Cookie9Sided, StepMarkTone.Primary),
            )
        },
        actions = {
            ContentSwap(targetState = isFinished, label = "publish_identity_primary_action") { submitted ->
                if (submitted) {
                    StepPrimaryButton(
                        text = stringResource(Res.string.publish_identity_done_action),
                        onClick = onBack,
                    )
                } else {
                    StepPrimaryButton(
                        text = stringResource(Res.string.publish_identity_confirm_action),
                        onClick = if (reviewPrompt != null) onConfirm else onRetry,
                        enabled = loaded != null || reviewPrompt != null,
                        busy = isBusy,
                    )
                }
            }
        },
        modifier = modifier,
    ) {
        Presence(visible = !isFinished) {
            PublishIdentityDisclosures(
                prompt = reviewPrompt,
                feedback = state.feedback,
                isPreparing =
                    !state.hasLoaded ||
                        state.activeAction == AtmosphereAction.Loading ||
                        state.activeAction == AtmosphereAction.ReviewingPublication,
            )
        }
    }
}

@Composable
private fun PublishIdentityDisclosures(
    prompt: PublicationReviewPrompt?,
    feedback: AtmosphereFeedback?,
    isPreparing: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        SettingsSummaryCard {
            SettingsFactRow(
                icon = Icons.Rounded.Public,
                title = stringResource(Res.string.publish_identity_becomes_public_title),
                text = stringResource(Res.string.publish_identity_becomes_public_body),
            )
        }

        SettingsSummaryCard {
            SettingsFactRow(
                icon = Icons.Rounded.Lock,
                title = stringResource(Res.string.publish_identity_private_title),
                text = stringResource(Res.string.publish_identity_private_body),
            )
        }

        val previousUsernames = prompt?.history?.previousUsernames.orEmpty()
        Presence(visible = previousUsernames.isNotEmpty()) {
            SettingsSummaryCard {
                SettingsFactRow(
                    icon = Icons.Rounded.History,
                    title = stringResource(Res.string.publish_identity_previous_handles_title),
                    text = previousUsernames.joinToString("\n") { "\u2066@$it\u2069" },
                )
            }
        }

        Presence(visible = isPreparing && prompt == null) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    LoadingIndicator(modifier = Modifier.size(SettingsDefaults.IconSize).loadingDescription())
                    Text(
                        text = stringResource(Res.string.publish_identity_review_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Presence(value = feedback) { currentFeedback ->
            val message =
                when (currentFeedback) {
                    AtmosphereFeedback.PasskeyFailed -> stringResource(Res.string.atmosphere_feedback_passkey_failed)
                    AtmosphereFeedback.PublicationFailed -> stringResource(Res.string.atmosphere_feedback_publication_failed)
                    else -> stringResource(Res.string.atmosphere_feedback_action_failed)
                }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
