@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.logdate.client.text.asString
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import app.logdate.ui.workspace.clearOfSupportingOverlap
import logdate.client.feature.location.timeline.generated.resources.Res
import logdate.client.feature.location.timeline.generated.resources.history_fit_day_on_map
import logdate.client.feature.location.timeline.generated.resources.history_map_slow_body
import logdate.client.feature.location.timeline.generated.resources.history_map_slow_title
import logdate.client.feature.location.timeline.generated.resources.history_marker_approx_distance
import logdate.client.feature.location.timeline.generated.resources.history_satellite_map
import logdate.client.feature.location.timeline.generated.resources.history_standard_map
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * What sits on the map itself: words at the start and controls at the end. They share one row, so neither covers the
 * other at any width or text size, and the row stays clear of the app bar, the status bar and a panel over the map.
 *
 * @param slow Whether the map is taking longer than usual to draw
 * @param selected The place chosen on the map, named beside it
 * @param showsControls Whether there is anything to fit on the map
 */
@Composable
internal fun HistoryMapOverlay(
    slow: Boolean,
    selected: HistoryMapMarker?,
    showsControls: Boolean,
    useHybridMap: Boolean,
    onFitDay: () -> Unit,
    onToggleMapType: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clearOfSupportingOverlap()) {
        Column(Modifier.weight(1f)) {
            Presence(visible = slow) { HistorySlowMapNotice() }
            Presence(value = selected) { marker -> HistorySelectedMarkerPill(marker) }
        }
        Presence(visible = showsControls, axis = PresenceAxis.None) {
            HistoryMapFloatingControls(useHybridMap, onFitDay, onToggleMapType)
        }
    }
}

@Composable
private fun HistoryMapFloatingControls(
    useHybridMap: Boolean,
    onFitDay: () -> Unit,
    onToggleMapType: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(Spacing.md),
        shape = MaterialTheme.shapes.large,
        color = colors.workspaceContainer(WorkspaceSurface.Raised).copy(alpha = 0.94f),
        tonalElevation = 2.dp,
    ) {
        Column {
            IconButton(onClick = onFitDay) {
                Icon(
                    Icons.Default.CenterFocusStrong,
                    contentDescription = stringResource(Res.string.history_fit_day_on_map),
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onToggleMapType) {
                Icon(
                    Icons.Default.Layers,
                    contentDescription =
                        stringResource(
                            if (useHybridMap) Res.string.history_standard_map else Res.string.history_satellite_map,
                        ),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Says the map is slow, on a surface of its own so the words stay readable over the map. */
@Composable
private fun HistorySlowMapNotice() {
    Surface(
        modifier = Modifier.padding(Spacing.md),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised),
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(stringResource(Res.string.history_map_slow_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(Res.string.history_map_slow_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistorySelectedMarkerPill(marker: HistoryMapMarker) {
    val colors = MaterialTheme.colorScheme
    val label = marker.label.asString()
    val pillLabel =
        if (marker.uncertaintyRadiusMeters > 0f && !marker.confirmedStay) {
            stringResource(Res.string.history_marker_approx_distance, label, marker.uncertaintyRadiusMeters.roundToInt())
        } else {
            label
        }
    Surface(
        modifier = Modifier.padding(Spacing.md),
        shape = CircleShape,
        color = colors.workspaceContainer(WorkspaceSurface.Raised).copy(alpha = 0.95f),
        tonalElevation = 2.dp,
    ) {
        Text(
            text = pillLabel,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
