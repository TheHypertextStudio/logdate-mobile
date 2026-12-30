@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.events.ui.calendarsync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.logdate.client.permissions.rememberCalendarPermissionState
import app.logdate.ui.common.MasterFeatureToggle
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsFeatureGroup
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.theme.Spacing
import logdate.client.feature.events.generated.resources.Res
import logdate.client.feature.events.generated.resources.calendar_sync_settings_activity_row_subtitle
import logdate.client.feature.events.generated.resources.calendar_sync_settings_activity_row_title
import logdate.client.feature.events.generated.resources.calendar_sync_settings_calendars_row_subtitle_none
import logdate.client.feature.events.generated.resources.calendar_sync_settings_calendars_row_subtitle_some
import logdate.client.feature.events.generated.resources.calendar_sync_settings_calendars_row_title
import logdate.client.feature.events.generated.resources.calendar_sync_settings_description
import logdate.client.feature.events.generated.resources.calendar_sync_settings_grant_action
import logdate.client.feature.events.generated.resources.calendar_sync_settings_grant_rationale
import logdate.client.feature.events.generated.resources.calendar_sync_settings_grant_title
import logdate.client.feature.events.generated.resources.calendar_sync_settings_master_toggle
import logdate.client.feature.events.generated.resources.calendar_sync_settings_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Calendar sync overview screen.
 *
 * Top-level entry into the device calendar import flow. Renders a permission state
 * machine first (rationale → grant → granted), then the master toggle, then two rows
 * that drill into the per-calendar picker and the recent imports list.
 */
@Composable
fun CalendarSyncSettingsScreen(
    onBack: () -> Unit,
    onNavigateToCalendars: () -> Unit,
    onNavigateToActivity: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalendarSyncOverviewViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val permissionState = rememberCalendarPermissionState()

    LaunchedEffect(permissionState.hasPermission, permissionState.permissionRequested) {
        viewModel.setPermissionState(
            when {
                permissionState.hasPermission -> PermissionState.Granted
                permissionState.permissionRequested -> PermissionState.Denied
                else -> PermissionState.Unknown
            },
        )
    }

    CalendarSyncSettingsContent(
        uiState = uiState,
        onBack = onBack,
        onRequestPermission = permissionState.requestPermission,
        onSyncEnabledToggled = viewModel::setSyncEnabled,
        onNavigateToCalendars = onNavigateToCalendars,
        onNavigateToActivity = onNavigateToActivity,
        modifier = modifier,
    )
}

@Composable
fun CalendarSyncSettingsContent(
    uiState: CalendarSyncOverviewUiState,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onSyncEnabledToggled: (Boolean) -> Unit,
    onNavigateToCalendars: () -> Unit,
    onNavigateToActivity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.calendar_sync_settings_title),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            item {
                Presence(visible = uiState.permissionState == PermissionState.Granted) {
                    SettingsFeatureGroup(enabled = uiState.isSyncEnabled) {
                        SettingsSection(
                            title = stringResource(Res.string.calendar_sync_settings_title),
                            modifier = edgePadding,
                        ) {
                            SettingsNavigationItem(
                                title = stringResource(Res.string.calendar_sync_settings_calendars_row_title),
                                description =
                                    if (uiState.selectedCalendarCount == 0) {
                                        stringResource(Res.string.calendar_sync_settings_calendars_row_subtitle_none)
                                    } else {
                                        stringResource(
                                            Res.string.calendar_sync_settings_calendars_row_subtitle_some,
                                            uiState.selectedCalendarCount,
                                            uiState.totalCalendarCount,
                                        )
                                    },
                                icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                                onClick = onNavigateToCalendars,
                            )
                            SettingsNavigationItem(
                                title = stringResource(Res.string.calendar_sync_settings_activity_row_title),
                                description = stringResource(Res.string.calendar_sync_settings_activity_row_subtitle),
                                icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = onNavigateToActivity,
                            )
                        }
                    }
                }
            }
        },
    ) {
        item {
            Text(
                text = stringResource(Res.string.calendar_sync_settings_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = edgePadding,
            )
        }

        item {
            ContentSwap(
                targetState = uiState.permissionState,
                contentKey = { it == PermissionState.Granted },
            ) { permissionState ->
                when (permissionState) {
                    PermissionState.Granted -> {
                        MasterFeatureToggle(
                            label = stringResource(Res.string.calendar_sync_settings_master_toggle),
                            checked = uiState.isSyncEnabled,
                            onCheckedChange = onSyncEnabledToggled,
                            modifier = edgePadding,
                        )
                    }

                    PermissionState.Denied,
                    PermissionState.Unknown,
                    -> {
                        PermissionRequestCard(
                            onRequestPermission = onRequestPermission,
                            modifier = edgePadding,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRequestCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSummaryCard(
        modifier = modifier,
        title = stringResource(Res.string.calendar_sync_settings_grant_title),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = stringResource(Res.string.calendar_sync_settings_grant_rationale),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onRequestPermission) {
                Text(stringResource(Res.string.calendar_sync_settings_grant_action))
            }
        }
    }
}
