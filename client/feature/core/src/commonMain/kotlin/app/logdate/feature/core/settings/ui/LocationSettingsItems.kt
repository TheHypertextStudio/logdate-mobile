@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.client.location.settings.LocationTrackingSettings
import app.logdate.ui.common.SettingsRow
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.location_setting_save_failed
import logdate.client.feature.core.generated.resources.location_setting_saving
import logdate.client.feature.core.generated.resources.location_settings_loading
import logdate.client.feature.core.generated.resources.location_settings_read_failed
import logdate.client.feature.core.generated.resources.location_settings_refreshing
import logdate.client.ui.generated.resources.common_retry
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Composable
internal fun LocationToggleSetting(
    title: String,
    description: String,
    state: LocationSettingsState,
    setting: LocationSetting,
    value: (LocationTrackingSettings) -> Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRetry: (LocationSetting) -> Unit,
    onReload: () -> Unit,
) {
    // The toggle and its feedback stay separate rows, so a settings section keeps spacing them.
    ContentSwap(targetState = state, contentKey = { it is LocationSettingsState.Available }) { shownState ->
        if (shownState is LocationSettingsState.Available) {
            ToggleSettingsItem(
                title = title,
                description = description,
                checked = value(shownState.settings),
                onCheckedChange = onCheckedChange,
                enabled = !shownState.isSaving(setting),
            )
        } else {
            LocationSettingAvailability(title, shownState, onReload)
        }
    }
    LocationOperationFeedback(state as? LocationSettingsState.Available, setting, onRetry)
}

@Composable
internal fun LocationSettingAvailability(
    title: String,
    state: LocationSettingsState,
    onReload: () -> Unit,
) {
    SettingsRow(
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                stringResource(
                    if (state ==
                        LocationSettingsState.Unavailable
                    ) {
                        Res.string.location_settings_read_failed
                    } else {
                        Res.string.location_settings_loading
                    },
                ),
            )
        },
        trailingContent = {
            ContentSwap(targetState = state == LocationSettingsState.Unavailable) { unavailable ->
                if (unavailable) {
                    TextButton(onClick = onReload, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(UiRes.string.common_retry))
                    }
                } else {
                    LocationSettingProgress()
                }
            }
        },
    )
}

@Composable
internal fun LocationReadFeedback(
    state: LocationSettingsState,
    onReload: () -> Unit,
) {
    val refreshing = (state as? LocationSettingsState.Available)?.takeIf { it.isRefreshing || it.refreshFailed }
    Presence(value = refreshing) { available ->
        LocationFeedbackRow(
            message =
                stringResource(
                    if (available.refreshFailed) Res.string.location_settings_read_failed else Res.string.location_settings_refreshing,
                ),
            pending = available.isRefreshing,
            failed = available.refreshFailed,
            onRetry = onReload,
        )
    }
}

@Composable
internal fun LocationOperationFeedback(
    state: LocationSettingsState.Available?,
    setting: LocationSetting,
    onRetry: (LocationSetting) -> Unit,
) {
    Presence(value = state?.operation(setting)?.takeIf { it != LocationSettingOperation.Idle }) { operation ->
        LocationFeedbackRow(
            message =
                stringResource(
                    if (operation is LocationSettingOperation.Failed) {
                        Res.string.location_setting_save_failed
                    } else {
                        Res.string.location_setting_saving
                    },
                ),
            pending = operation is LocationSettingOperation.Saving,
            failed = operation is LocationSettingOperation.Failed,
            onRetry = { onRetry(setting) },
        )
    }
}

@Composable
private fun LocationFeedbackRow(
    message: String,
    pending: Boolean,
    failed: Boolean,
    onRetry: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Presence(visible = pending, axis = PresenceAxis.Horizontal) { LocationSettingProgress() }
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Presence(visible = failed, axis = PresenceAxis.Horizontal) {
            TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(UiRes.string.common_retry))
            }
        }
    }
}

@Composable
private fun LocationSettingProgress() {
    val reduceMotion by rememberSystemReduceMotion()
    ContentSwap(targetState = reduceMotion) { shownReduceMotion ->
        if (shownReduceMotion) {
            Icon(Icons.Default.HourglassEmpty, contentDescription = null, modifier = Modifier.size(20.dp))
        } else {
            LoadingIndicator(modifier = Modifier.size(20.dp))
        }
    }
}
