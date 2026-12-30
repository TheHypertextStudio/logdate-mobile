@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.client.location.settings.LocationCaptureMode
import app.logdate.client.location.settings.LocationTrackingSettings
import app.logdate.ui.common.MasterFeatureToggle
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsFeatureGroup
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.location_data_privacy_note
import logdate.client.feature.core.generated.resources.location_data_stored_on_device
import logdate.client.feature.core.generated.resources.location_enable_background_tracking
import logdate.client.feature.core.generated.resources.location_services
import logdate.client.feature.core.generated.resources.location_settings
import logdate.client.feature.core.generated.resources.location_timeline
import logdate.client.feature.core.generated.resources.location_timeline_description
import logdate.client.feature.core.generated.resources.location_tracking_options
import logdate.client.feature.core.generated.resources.location_tracking_options_description
import logdate.client.feature.core.generated.resources.location_update_interval
import logdate.client.feature.core.generated.resources.location_update_interval_description
import logdate.client.feature.core.generated.resources.view_location_timeline
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Location settings overview screen with navigation to detail screens.
 *
 * Shows the primary background tracking toggle, a tracking mode selector,
 * and navigation items to detail screens for tracking options and interval.
 */
@Composable
fun LocationSettingsScreen(
    onBack: () -> Unit,
    onOpenLocationTimeline: (() -> Unit)? = null,
    onShowLocationTimeline: (() -> Unit)? = onOpenLocationTimeline,
    onNavigateToTrackingOptions: () -> Unit = {},
    onNavigateToInterval: () -> Unit = {},
    viewModel: LocationSettingsViewModel = koinViewModel(),
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LocationSettingsContent(
        state = uiState,
        onBack = onBack,
        onToggleBackgroundTracking = viewModel::toggleBackgroundTracking,
        onSetCaptureMode = viewModel::setCaptureMode,
        onShowLocationTimeline = onShowLocationTimeline,
        onNavigateToTrackingOptions = onNavigateToTrackingOptions,
        onNavigateToInterval = onNavigateToInterval,
        onRetry = viewModel::retry,
        onReload = viewModel::reload,
        modifier = modifier,
    )
}

@Composable
fun LocationSettingsContent(
    settings: LocationTrackingSettings,
    onBack: () -> Unit,
    onToggleBackgroundTracking: (Boolean) -> Unit,
    onSetCaptureMode: (LocationCaptureMode) -> Unit,
    onShowLocationTimeline: (() -> Unit)? = null,
    onNavigateToTrackingOptions: () -> Unit,
    onNavigateToInterval: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LocationSettingsContent(
        state = LocationSettingsState.Available(settings),
        onBack = onBack,
        onToggleBackgroundTracking = onToggleBackgroundTracking,
        onSetCaptureMode = onSetCaptureMode,
        onShowLocationTimeline = onShowLocationTimeline,
        onNavigateToTrackingOptions = onNavigateToTrackingOptions,
        onNavigateToInterval = onNavigateToInterval,
        modifier = modifier,
    )
}

@Composable
fun LocationSettingsContent(
    state: LocationSettingsState,
    onBack: () -> Unit,
    onToggleBackgroundTracking: (Boolean) -> Unit,
    onSetCaptureMode: (LocationCaptureMode) -> Unit,
    onShowLocationTimeline: (() -> Unit)?,
    onNavigateToTrackingOptions: () -> Unit,
    onNavigateToInterval: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (LocationSetting) -> Unit = {},
    onReload: () -> Unit = {},
) {
    val available = state as? LocationSettingsState.Available
    val settings = available?.settings
    val trackingEnabled = settings?.backgroundTrackingEnabled == true
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)

    SettingsScaffold(
        title = stringResource(Res.string.location_settings),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            if (settings != null && trackingEnabled && settings.captureMode == LocationCaptureMode.PASSIVE) {
                item {
                    SettingsFeatureGroup(enabled = trackingEnabled) {
                        MaterialContainer(modifier = edgePadding) {
                            SettingsNavigationItem(
                                title = stringResource(Res.string.location_update_interval),
                                description = stringResource(Res.string.location_update_interval_description),
                                onClick = onNavigateToInterval,
                            )
                        }
                    }
                }
            }

            if (onShowLocationTimeline != null) {
                item {
                    SettingsSection(
                        title = stringResource(Res.string.location_timeline),
                        modifier = edgePadding,
                    ) {
                        SettingsNavigationItem(
                            title = stringResource(Res.string.view_location_timeline),
                            description = stringResource(Res.string.location_timeline_description),
                            icon = { Icon(Icons.Rounded.Timeline, contentDescription = null) },
                            onClick = onShowLocationTimeline,
                        )
                    }
                }
            }

            item {
                SettingsFactRow(
                    icon = Icons.Rounded.LocationOn,
                    title = stringResource(Res.string.location_data_stored_on_device),
                    text = stringResource(Res.string.location_data_privacy_note),
                    modifier = edgePadding,
                )
            }
        },
    ) {
        item {
            ContentSwap(targetState = state, contentKey = { it is LocationSettingsState.Available }) { shownState ->
                val shownAvailable = shownState as? LocationSettingsState.Available
                if (shownAvailable != null) {
                    MasterFeatureToggle(
                        label = stringResource(Res.string.location_enable_background_tracking),
                        checked = shownAvailable.settings.backgroundTrackingEnabled,
                        onCheckedChange = onToggleBackgroundTracking,
                        enabled = !shownAvailable.isSaving(LocationSetting.BACKGROUND_TRACKING),
                        modifier = edgePadding.fillMaxWidth(),
                    )
                } else {
                    MaterialContainer(modifier = edgePadding) {
                        LocationSettingAvailability(
                            title = stringResource(Res.string.location_enable_background_tracking),
                            state = shownState,
                            onReload = onReload,
                        )
                    }
                }
            }
        }

        item {
            LocationReadFeedback(state, onReload)
            LocationOperationFeedback(available, LocationSetting.BACKGROUND_TRACKING, onRetry)
        }

        item {
            SettingsFeatureGroup(enabled = trackingEnabled) {
                SettingsSection(
                    title = stringResource(Res.string.location_services),
                    modifier = edgePadding,
                ) {
                    SettingsNavigationItem(
                        title = stringResource(Res.string.location_tracking_options),
                        description = stringResource(Res.string.location_tracking_options_description),
                        onClick = onNavigateToTrackingOptions,
                    )
                }
            }
        }

        if (settings != null) {
            item {
                SettingsFeatureGroup(enabled = trackingEnabled) {
                    Presence(visible = trackingEnabled) {
                        CaptureModeSelector(
                            currentMode = settings.captureMode,
                            onModeSelected = onSetCaptureMode,
                            modifier = edgePadding,
                            state = state,
                            onRetry = onRetry,
                        )
                    }
                }
            }
        }
    }
}
