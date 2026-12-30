@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.location.settings.LocationTrackingSettings
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.common.sliderValue
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.location_interval_name
import logdate.client.feature.core.generated.resources.location_interval_selected_frequency
import logdate.client.feature.core.generated.resources.location_interval_value
import logdate.client.feature.core.generated.resources.location_tracking_battery_note
import logdate.client.feature.core.generated.resources.location_update_frequency
import logdate.client.feature.core.generated.resources.location_update_interval
import logdate.client.feature.core.generated.resources.tracking_interval
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LocationIntervalScreen(
    onBack: () -> Unit,
    viewModel: LocationSettingsViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LocationIntervalContent(
        state = state,
        onBack = onBack,
        onUpdateTrackingInterval = viewModel::updateTrackingInterval,
        onRetry = viewModel::retry,
        onReload = viewModel::reload,
        modifier = modifier,
    )
}

@Composable
fun LocationIntervalContent(
    settings: LocationTrackingSettings,
    onBack: () -> Unit,
    onUpdateTrackingInterval: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LocationIntervalContent(LocationSettingsState.Available(settings), onBack, onUpdateTrackingInterval, modifier)
}

@Composable
fun LocationIntervalContent(
    state: LocationSettingsState,
    onBack: () -> Unit,
    onUpdateTrackingInterval: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (LocationSetting) -> Unit = {},
    onReload: () -> Unit = {},
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.location_update_interval),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                SettingsSummaryCard(modifier = edgePadding) {
                    Text(
                        stringResource(Res.string.location_tracking_battery_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) {
        item {
            SettingsSection(
                title = stringResource(Res.string.tracking_interval),
                modifier = edgePadding,
            ) {
                LocationIntervalEditor(state, onUpdateTrackingInterval, onRetry, onReload)
            }
        }
    }
}

@Composable
private fun LocationIntervalEditor(
    state: LocationSettingsState,
    onUpdate: (Long) -> Unit,
    onRetry: (LocationSetting) -> Unit,
    onReload: () -> Unit,
) {
    ContentSwap(targetState = state, contentKey = { it is LocationSettingsState.Available }) { shownState ->
        if (shownState is LocationSettingsState.Available) {
            LocationIntervalSlider(shownState, onUpdate, onRetry, onReload)
        } else {
            LocationSettingAvailability(stringResource(Res.string.tracking_interval), shownState, onReload)
        }
    }
}

@Composable
private fun LocationIntervalSlider(
    available: LocationSettingsState.Available,
    onUpdate: (Long) -> Unit,
    onRetry: (LocationSetting) -> Unit,
    onReload: () -> Unit,
) {
    val intervalOptions = listOf(2L, 5L, 10L, 15L, 30L, 60L, 120L)
    val persistedMinutes = available.settings.minimumPersistIntervalMinutes
    val persistedIndex = intervalOptions.indexOfLast { it <= persistedMinutes }.coerceAtLeast(0)
    var selectedIndex by remember(persistedMinutes) { mutableFloatStateOf(persistedIndex.toFloat()) }
    val selectedMinutes = intervalOptions[selectedIndex.toInt().coerceIn(0, intervalOptions.lastIndex)]

    Column(Modifier.padding(Spacing.md), verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
        LocationReadFeedback(available, onReload)
        Text(stringResource(Res.string.location_update_frequency, persistedMinutes), style = MaterialTheme.typography.bodyLarge)
        Slider(
            state =
                rememberControlledSliderState(
                    value = selectedIndex,
                    steps = intervalOptions.size - 2,
                    valueRange = 0f..intervalOptions.lastIndex.toFloat(),
                ),
            onValueChange = { selectedIndex = it },
            onValueChangeFinished = { onUpdate(intervalOptions[selectedIndex.toInt().coerceIn(0, intervalOptions.lastIndex)]) },
            enabled = !available.isSaving(LocationSetting.INTERVAL),
            modifier =
                Modifier.fillMaxWidth().sliderValue(
                    name = stringResource(Res.string.location_interval_name),
                    value = stringResource(Res.string.location_interval_value, selectedMinutes),
                ),
        )
        Presence(value = selectedMinutes.takeIf { it != persistedMinutes }) { shownMinutes ->
            Text(
                stringResource(Res.string.location_interval_selected_frequency, shownMinutes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LocationOperationFeedback(available, LocationSetting.INTERVAL, onRetry)
    }
}
