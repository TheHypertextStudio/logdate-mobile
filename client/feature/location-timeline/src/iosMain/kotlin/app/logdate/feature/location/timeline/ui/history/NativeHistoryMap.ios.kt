@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import app.logdate.shared.model.location.LocationDayItem
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.workspace.PanelHeader
import app.logdate.ui.workspace.clearOfSupportingOverlap
import logdate.client.feature.location.timeline.generated.resources.Res
import logdate.client.feature.location.timeline.generated.resources.history_map_unavailable_on_device
import logdate.client.feature.location.timeline.generated.resources.history_map_unavailable_on_device_body
import org.jetbrains.compose.resources.stringResource

@Composable
internal actual fun NativeHistoryMap(
    items: List<LocationDayItem>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier,
    onInteraction: () -> Unit,
    historyKey: String?,
    isPlacesCollection: Boolean,
    isToday: Boolean,
    replaySample: ReplaySample?,
    fallbackCenter: HistoryCoordinate?,
    showStatus: Boolean,
    onReadyChanged: (Boolean) -> Unit,
) {
    SideEffect { onReadyChanged(false) }
    Presence(visible = showStatus, axis = PresenceAxis.None) {
        PanelHeader(
            stringResource(Res.string.history_map_unavailable_on_device),
            modifier.clearOfSupportingOverlap(),
            stringResource(Res.string.history_map_unavailable_on_device_body),
        )
    }
}
