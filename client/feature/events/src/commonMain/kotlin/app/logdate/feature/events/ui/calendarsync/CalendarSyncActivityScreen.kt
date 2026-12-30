@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.events.ui.calendarsync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.logdate.shared.model.Event
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.common.formatting.dateAndClockTimeRange
import app.logdate.ui.theme.Spacing
import logdate.client.feature.events.generated.resources.Res
import logdate.client.feature.events.generated.resources.calendar_sync_activity_empty
import logdate.client.feature.events.generated.resources.calendar_sync_activity_title
import logdate.client.feature.events.generated.resources.calendar_sync_settings_activity_row_subtitle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

/**
 * Recent imports list. Shows every event LogDate mirrored from the device calendar,
 * sorted newest-first. Tapping a row navigates into the regular event detail screen via
 * [onNavigateToEvent] so the user can edit metadata or attach captures.
 */
@Composable
fun CalendarSyncActivityScreen(
    onBack: () -> Unit,
    onNavigateToEvent: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalendarSyncActivityViewModel = koinViewModel(),
) {
    val events by viewModel.events.collectAsState()

    CalendarSyncActivityContent(
        events = events,
        onBack = onBack,
        onNavigateToEvent = onNavigateToEvent,
        modifier = modifier,
    )
}

@Composable
fun CalendarSyncActivityContent(
    events: List<Event>,
    onBack: () -> Unit,
    onNavigateToEvent: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    val edgePadding = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding)
    SettingsScaffold(
        title = stringResource(Res.string.calendar_sync_activity_title),
        onBack = onBack,
        modifier = modifier,
        secondaryContent = {
            if (events.isEmpty()) {
                item {
                    Text(
                        text = stringResource(Res.string.calendar_sync_activity_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = edgePadding,
                    )
                }
            } else {
                items(items = events, key = { event -> event.id.toString() }) { event ->
                    MaterialContainer(modifier = edgePadding) {
                        SettingsNavigationItem(
                            title = event.title,
                            description = event.startTime.dateAndClockTimeRange(end = event.endTime, isAllDay = event.isAllDay),
                            onClick = { onNavigateToEvent(event.id) },
                        )
                    }
                }
            }
        },
    ) {
        item {
            ImportedEventsSummaryHeader(importedCount = events.size, modifier = edgePadding)
        }
    }
}

@Composable
private fun ImportedEventsSummaryHeader(
    importedCount: Int,
    modifier: Modifier = Modifier,
) {
    SettingsSummaryCard(
        modifier = modifier,
        title = stringResource(Res.string.calendar_sync_activity_title),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = importedCount.toString(),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(Res.string.calendar_sync_settings_activity_row_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
