@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui.watch.v2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.domain.watch.SharedPreferenceKey
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.SettingsChoiceItem
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SimpleSettingsItem
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.watch_capture_mood
import logdate.client.feature.core.generated.resources.watch_capture_mood_description
import logdate.client.feature.core.generated.resources.watch_capture_places
import logdate.client.feature.core.generated.resources.watch_capture_places_description
import logdate.client.feature.core.generated.resources.watch_capture_section
import logdate.client.feature.core.generated.resources.watch_library_days
import logdate.client.feature.core.generated.resources.watch_library_days_cancel
import logdate.client.feature.core.generated.resources.watch_library_days_value
import logdate.client.feature.core.generated.resources.watch_library_on_this_day
import logdate.client.feature.core.generated.resources.watch_library_on_this_day_description
import logdate.client.feature.core.generated.resources.watch_library_rewind
import logdate.client.feature.core.generated.resources.watch_library_rewind_description
import logdate.client.feature.core.generated.resources.watch_library_section
import logdate.client.feature.core.generated.resources.watch_preferences_loading
import logdate.client.feature.core.generated.resources.watch_preferences_save_failed
import org.jetbrains.compose.resources.stringResource

@Composable
fun WatchCompanionSections(
    state: WatchCompanionPreferences?,
    saving: Boolean,
    saveFailed: Boolean,
    onDays: (Int) -> Unit,
    onThisDay: (Boolean) -> Unit,
    onRewind: (Boolean) -> Unit,
    onPlaces: (Boolean) -> Unit,
    onMood: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onAudioDownloads: (app.logdate.client.domain.watch.WatchAudioDownloadPolicy) -> Unit = {},
    captureActions: @Composable () -> Unit = {},
) {
    Column(modifier, verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
        Presence(visible = saveFailed) {
            Text(stringResource(Res.string.watch_preferences_save_failed), color = MaterialTheme.colorScheme.error)
        }
        ContentSwap(targetState = state, contentKey = { it == null }, label = "watch_companion_preferences") { shownState ->
            if (shownState == null) {
                WatchPreferencesLoading()
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    WatchPreferenceSections(
                        state = shownState,
                        saving = saving,
                        onDays = onDays,
                        onThisDay = onThisDay,
                        onRewind = onRewind,
                        onPlaces = onPlaces,
                        onMood = onMood,
                        onAudioDownloads = onAudioDownloads,
                        captureActions = captureActions,
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchPreferencesLoading() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(Res.string.watch_preferences_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WatchPreferenceSections(
    state: WatchCompanionPreferences,
    saving: Boolean,
    onDays: (Int) -> Unit,
    onThisDay: (Boolean) -> Unit,
    onRewind: (Boolean) -> Unit,
    onPlaces: (Boolean) -> Unit,
    onMood: (Boolean) -> Unit,
    onAudioDownloads: (app.logdate.client.domain.watch.WatchAudioDownloadPolicy) -> Unit,
    captureActions: @Composable () -> Unit,
) {
    SettingsSection(title = stringResource(Res.string.watch_library_section)) {
        WatchLibraryDaysItem(state.days, !saving, onDays)
        ToggleSettingsItem(
            title = stringResource(Res.string.watch_library_on_this_day),
            description = stringResource(Res.string.watch_library_on_this_day_description),
            checked = state.onThisDay,
            onCheckedChange = onThisDay,
            enabled = !saving,
        )
        ToggleSettingsItem(
            title = stringResource(Res.string.watch_library_rewind),
            description = stringResource(Res.string.watch_library_rewind_description),
            checked = state.rewind,
            onCheckedChange = onRewind,
            enabled = !saving,
        )
        WatchAudioDownloadPolicyItem(state.audioDownloads, !saving, onAudioDownloads)
    }
    SettingsSection(title = stringResource(Res.string.watch_capture_section)) {
        captureActions()
        ToggleSettingsItem(
            title = stringResource(Res.string.watch_capture_places),
            description = stringResource(Res.string.watch_capture_places_description),
            checked = state.places,
            onCheckedChange = onPlaces,
            enabled = !saving,
        )
        ToggleSettingsItem(
            title = stringResource(Res.string.watch_capture_mood),
            description = stringResource(Res.string.watch_capture_mood_description),
            checked = state.moodAfterRecording,
            onCheckedChange = onMood,
            enabled = !saving,
        )
    }
}

@Composable
private fun WatchLibraryDaysItem(
    days: Int,
    enabled: Boolean,
    onDays: (Int) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    SimpleSettingsItem(
        title = stringResource(Res.string.watch_library_days),
        description = stringResource(Res.string.watch_library_days_value, days),
        onClick = { choosing = true },
        enabled = enabled,
        action = { Icon(Icons.Default.ExpandMore, contentDescription = null) },
    )
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(Res.string.watch_library_days), modifier = Modifier.headingText()) },
            text = {
                Column {
                    SharedPreferenceKey.WINDOW_DAY_CHOICES.sorted().forEach { choice ->
                        SettingsChoiceItem(
                            title = stringResource(Res.string.watch_library_days_value, choice),
                            selected = choice == days,
                            onClick = {
                                choosing = false
                                onDays(choice)
                            },
                            enabled = enabled,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { choosing = false },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(Res.string.watch_library_days_cancel)) }
            },
        )
    }
}
