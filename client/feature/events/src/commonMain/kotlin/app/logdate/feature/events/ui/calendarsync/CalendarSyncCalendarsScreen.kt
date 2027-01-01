@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.events.ui.calendarsync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.logdate.client.calendar.DeviceCalendar
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.ToggleSettingsItem
import app.logdate.ui.theme.Spacing
import logdate.client.feature.events.generated.resources.Res
import logdate.client.feature.events.generated.resources.calendar_sync_calendars_default_label
import logdate.client.feature.events.generated.resources.calendar_sync_calendars_empty
import logdate.client.feature.events.generated.resources.calendar_sync_calendars_title
import logdate.client.feature.events.generated.resources.calendar_sync_settings_calendars_row_subtitle_none
import logdate.client.feature.events.generated.resources.calendar_sync_settings_calendars_row_subtitle_some
import logdate.client.feature.events.generated.resources.calendar_sync_settings_grant_rationale
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Per-account calendar picker.
 *
 * Calendars are loaded once on entry and grouped by their account name.
 * Toggles auto-save through the ViewModel — there is no save button.
 */
@Composable
fun CalendarSyncCalendarsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalendarSyncCalendarsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()

    CalendarSyncCalendarsContent(
        state = state,
        onBack = onBack,
        onToggle = viewModel::toggleCalendar,
        modifier = modifier,
    )
}

@Composable
fun CalendarSyncCalendarsContent(
    state: CalendarSyncCalendarsUiState,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groupedByAccount =
        remember(state.calendars) {
            state.calendars.groupBy { it.accountName }
        }
    val isEmpty = state.calendars.isEmpty() && !state.isLoading
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)

    SettingsScaffold(
        title = stringResource(Res.string.calendar_sync_calendars_title),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            if (isEmpty) {
                item {
                    Text(
                        text = stringResource(Res.string.calendar_sync_calendars_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = edgePadding,
                    )
                }
            } else {
                for ((accountName, calendars) in groupedByAccount) {
                    item(key = "account:$accountName") {
                        AccountSection(
                            accountName = accountName,
                            calendars = calendars,
                            selectedIds = state.selectedIds,
                            onToggle = onToggle,
                            modifier = edgePadding,
                        )
                    }
                }
            }
        },
    ) {
        item {
            CalendarsSummaryHeader(state = state, modifier = edgePadding)
        }
    }
}

@Composable
private fun CalendarsSummaryHeader(
    state: CalendarSyncCalendarsUiState,
    modifier: Modifier = Modifier,
) {
    val total = state.calendars.size
    val selectedCount = state.calendars.count { it.id in state.selectedIds }
    val selectionLabel =
        if (selectedCount == 0) {
            stringResource(Res.string.calendar_sync_settings_calendars_row_subtitle_none)
        } else {
            stringResource(
                Res.string.calendar_sync_settings_calendars_row_subtitle_some,
                selectedCount,
                total,
            )
        }

    SettingsSummaryCard(
        modifier = modifier,
        title = stringResource(Res.string.calendar_sync_calendars_title),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = selectionLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(Res.string.calendar_sync_settings_grant_rationale),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AccountSection(
    accountName: String,
    calendars: List<DeviceCalendar>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsSection(title = accountName, modifier = modifier) {
        calendars.forEach { calendar ->
            CalendarRow(calendar = calendar, selected = calendar.id in selectedIds, onToggle = onToggle)
        }
    }
}

@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    selected: Boolean,
    onToggle: (String) -> Unit,
) {
    ToggleSettingsItem(
        title = calendar.displayName,
        description = if (calendar.isPrimary) stringResource(Res.string.calendar_sync_calendars_default_label) else null,
        checked = selected,
        onCheckedChange = { onToggle(calendar.id) },
        leadingContent = { CalendarColorBadge(color = calendar.color) },
    )
}

@Composable
private fun CalendarColorBadge(color: Long?) {
    val accent = color?.let { argb -> Color(argb.toInt()) } ?: MaterialTheme.colorScheme.primary
    Box(
        modifier =
            Modifier
                .size(SettingsDefaults.IconBadgeSize)
                .clip(MaterialTheme.shapes.medium)
                .background(accent),
    )
}
