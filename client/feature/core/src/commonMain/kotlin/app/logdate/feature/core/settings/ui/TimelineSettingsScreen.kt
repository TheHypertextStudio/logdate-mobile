@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.domain.dayboundary.HealthConnectStatus
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.day_schedule
import logdate.client.feature.core.generated.resources.day_schedule_summary_off
import logdate.client.feature.core.generated.resources.day_schedule_summary_on
import logdate.client.feature.core.generated.resources.day_schedule_summary_paused
import logdate.client.feature.core.generated.resources.timeline_settings
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Hub screen for timeline-related settings.
 *
 * Navigable from: Settings Overview > Personal > Timeline.
 */
@Composable
fun TimelineSettingsScreen(
    onBack: () -> Unit,
    onNavigateToDayBoundary: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TimelineSettingsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onScreenResumed() }

    ContentSwap(targetState = uiState.preferences, contentKey = { it.values == null }) { preferences ->
        val values = preferences.values
        if (values == null) {
            DayScheduleReadContent(
                title = stringResource(Res.string.timeline_settings),
                state = preferences,
                onBack = onBack,
                onRetry = viewModel::retryPreferences,
                modifier = modifier,
            )
        } else {
            TimelineSettingsContent(
                onBack = onBack,
                onNavigateToDayBoundary = onNavigateToDayBoundary,
                sleepBasedBoundariesEnabled = values.settings.sleepBasedBoundariesEnabled,
                healthConnectStatus = uiState.healthConnectStatus,
                modifier = modifier,
                readState = preferences,
                onRetryPreferences = viewModel::retryPreferences,
            )
        }
    }
}

@Composable
fun TimelineSettingsContent(
    onBack: () -> Unit,
    onNavigateToDayBoundary: () -> Unit,
    sleepBasedBoundariesEnabled: Boolean,
    healthConnectStatus: HealthConnectStatus,
    modifier: Modifier = Modifier,
    readState: DaySchedulePreferencesState? = null,
    onRetryPreferences: () -> Unit = {},
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.timeline_settings),
        onBack = onBack,
        modifier = modifier,
    ) {
        item {
            MaterialContainer(modifier = edgePadding) {
                Presence(value = readState?.takeIf { it.isPendingOrUnavailable() }) { shownReadState ->
                    Column(modifier = edgePadding) {
                        DayScheduleReadFeedback(shownReadState, onRetryPreferences)
                    }
                }
                SettingsNavigationItem(
                    title = stringResource(Res.string.day_schedule),
                    description =
                        stringResource(
                            resolveDayBoundarySummaryText(
                                sleepBasedBoundariesEnabled = sleepBasedBoundariesEnabled,
                                healthConnectStatus = healthConnectStatus,
                            ),
                        ),
                    icon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
                    onClick = onNavigateToDayBoundary,
                )
            }
        }
    }
}

internal fun resolveDayBoundarySummaryText(
    sleepBasedBoundariesEnabled: Boolean,
    healthConnectStatus: HealthConnectStatus,
): StringResource =
    when {
        !sleepBasedBoundariesEnabled -> Res.string.day_schedule_summary_off

        healthConnectStatus == HealthConnectStatus.CONNECTED ||
            healthConnectStatus == HealthConnectStatus.CHECKING
        -> Res.string.day_schedule_summary_on

        else -> Res.string.day_schedule_summary_paused
    }
