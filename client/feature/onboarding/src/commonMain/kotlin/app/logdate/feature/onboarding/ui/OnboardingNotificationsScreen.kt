@file:Suppress(
    "ktlint:standard:function-naming",
    "ktlint:standard:no-wildcard-imports",
)
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.onboarding.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import app.logdate.client.domain.reminders.ReminderPreferences
import app.logdate.client.domain.reminders.ReminderPreferencesState
import app.logdate.client.permissions.rememberNotificationPermissionState
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.step.StepHeroIcon
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkTone
import app.logdate.ui.step.StepPrimaryButton
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.step.StepSecondaryButton
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.launch
import logdate.client.feature.onboarding.generated.resources.*
import logdate.client.feature.onboarding.generated.resources.Res
import logdate.client.ui.generated.resources.common_continue
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import logdate.client.ui.generated.resources.Res as UiRes

const val ONBOARDING_NOTIFICATIONS_ROOT_TAG = "onboarding_notifications_root"
const val ONBOARDING_NOTIFICATIONS_PRIMARY_TAG = "onboarding_notifications_primary"
const val ONBOARDING_NOTIFICATIONS_SKIP_TAG = "onboarding_notifications_skip"

@Composable
fun OnboardingNotificationsScreen(
    onBack: (() -> Unit)?,
    onNext: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val reminders = koinInject<ReminderPreferences>()
    val reminderState by remember(reminders) { reminders.observe() }.collectAsState(ReminderPreferencesState())
    ContentSwap(targetState = reminderState.ready && reminderState.rolloutEnabled) { reminderStep ->
        if (reminderStep) {
            ReminderOnboardingNotificationsStep(
                onBack = onBack,
                onNext = onNext,
                preferences = reminders,
                state = reminderState,
                markHandled = viewModel::markNotificationsHandled,
            )
        } else {
            val recommendationsEnabled by viewModel.recommendationsEnabled.collectAsState()
            val permissionState = rememberNotificationPermissionState()
            val coroutineScope = rememberCoroutineScope()
            var isSaving by remember { mutableStateOf(false) }
            var errorMessage by remember { mutableStateOf<String?>(null) }
            val hasDecision = permissionState.hasPermission || permissionState.permissionRequested

            fun finish() {
                if (isSaving) return
                coroutineScope.launch {
                    isSaving = true
                    errorMessage = null
                    viewModel
                        .markNotificationsHandled()
                        .onSuccess {
                            isSaving = false
                            onNext()
                        }.onFailure {
                            errorMessage = getString(Res.string.onboarding_error_save_notifications)
                            isSaving = false
                        }
                }
            }

            // Once the permission dialog closes, move on with that answer instead of waiting for another tap.
            LaunchedEffect(permissionState.permissionRequested) {
                if (permissionState.permissionRequested) finish()
            }

            OnboardingNotificationsContent(
                onBack = onBack,
                onPrimaryAction = { if (hasDecision) finish() else permissionState.requestPermission() },
                onSkip = { finish() },
                recommendationsEnabled = recommendationsEnabled,
                hasDecision = hasDecision,
                isSaving = isSaving || permissionState.isRequestInFlight || !reminderState.ready,
                errorMessage = errorMessage,
            )
        }
    }
}

@Composable
fun OnboardingNotificationsContent(
    onBack: (() -> Unit)?,
    onPrimaryAction: () -> Unit,
    onSkip: () -> Unit,
    recommendationsEnabled: Boolean,
    hasDecision: Boolean,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    remindersEnabled: Boolean? = null,
) {
    val now = stringResource(Res.string.onboarding_notifications_preview_time)
    val dayAgo = stringResource(Res.string.onboarding_notifications_preview_time_day)
    val twoDaysAgo = stringResource(Res.string.onboarding_notifications_preview_time_two_days)
    val bodyText: String
    val previews: List<PreviewNotification>
    if (remindersEnabled != null) {
        bodyText = stringResource(Res.string.onboarding_reminders_body)
        val title = stringResource(Res.string.onboarding_reminders_preview_title)
        val body = stringResource(Res.string.onboarding_reminders_preview_body)
        previews =
            listOf(
                PreviewNotification(title, body, now),
                PreviewNotification(title, body, dayAgo),
                PreviewNotification(title, body, twoDaysAgo),
            )
    } else if (recommendationsEnabled) {
        bodyText = stringResource(Res.string.onboarding_notifications_body_with_recommendations)
        val title = stringResource(Res.string.onboarding_notifications_preview_prompt_title)
        previews =
            listOf(
                PreviewNotification(title, stringResource(Res.string.onboarding_notifications_preview_prompt_body), now),
                PreviewNotification(
                    title,
                    stringResource(Res.string.onboarding_notifications_preview_prompt_body_day),
                    dayAgo,
                ),
                PreviewNotification(
                    title,
                    stringResource(Res.string.onboarding_notifications_preview_prompt_body_two_days),
                    twoDaysAgo,
                ),
            )
    } else {
        bodyText = stringResource(Res.string.onboarding_notifications_body_without_recommendations)
        previews =
            listOf(
                PreviewNotification(
                    stringResource(Res.string.onboarding_notifications_preview_update_title),
                    stringResource(Res.string.onboarding_notifications_preview_update_body),
                    now,
                ),
            )
    }
    val primaryActionLabel =
        if (remindersEnabled == false || (remindersEnabled == true && !hasDecision)) {
            stringResource(Res.string.onboarding_reminders_enable)
        } else if (hasDecision) {
            stringResource(UiRes.string.common_continue)
        } else {
            stringResource(Res.string.onboarding_notifications_enable)
        }

    StepScaffold(
        title =
            stringResource(
                if (remindersEnabled ==
                    null
                ) {
                    Res.string.onboarding_notifications_title
                } else {
                    Res.string.onboarding_reminders_title
                },
            ),
        onBack = onBack,
        modifier = Modifier.testTag(ONBOARDING_NOTIFICATIONS_ROOT_TAG),
        supportingText = bodyText,
        hero = {
            StepHeroIcon(
                Icons.Rounded.NotificationsActive,
                mark = StepMark(MaterialShapes.Cookie12Sided, StepMarkTone.Secondary),
            )
        },
        headerAlignment = Alignment.CenterHorizontally,
        actions = {
            StepPrimaryButton(
                text = primaryActionLabel,
                onClick = onPrimaryAction,
                busy = isSaving,
                modifier = Modifier.testTag(ONBOARDING_NOTIFICATIONS_PRIMARY_TAG),
            )
            StepSecondaryButton(
                text =
                    stringResource(
                        if (remindersEnabled == null) {
                            Res.string.onboarding_notifications_not_now
                        } else {
                            Res.string.onboarding_reminders_not_now
                        },
                    ),
                onClick = onSkip,
                enabled = !isSaving,
                modifier = Modifier.testTag(ONBOARDING_NOTIFICATIONS_SKIP_TAG),
            )
            OnboardingActionError(errorMessage)
        },
    ) {
        NotificationStack(previews)
    }
}

@Preview
@Composable
private fun OnboardingNotificationsScreenPreview_WithRecommendations() {
    LogDateTheme {
        OnboardingNotificationsContent(
            onBack = {},
            onPrimaryAction = {},
            onSkip = {},
            recommendationsEnabled = true,
            hasDecision = false,
        )
    }
}

@Preview
@Composable
private fun OnboardingNotificationsScreenPreview_WithoutRecommendations() {
    LogDateTheme {
        OnboardingNotificationsContent(
            onBack = {},
            onPrimaryAction = {},
            onSkip = {},
            recommendationsEnabled = false,
            hasDecision = true,
        )
    }
}
