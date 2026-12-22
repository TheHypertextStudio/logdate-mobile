@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.events.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import app.logdate.shared.model.Place
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.ClassicListItem
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.theme.Spacing
import logdate.client.feature.events.generated.resources.Res
import logdate.client.feature.events.generated.resources.event_detail_choose_place
import logdate.client.feature.events.generated.resources.event_place_picker_empty
import logdate.client.feature.events.generated.resources.event_place_picker_no_place
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Adaptive picker for choosing the place attached to an event.
 *
 * Renders as a [ModalBottomSheet] on compact widths and an [AlertDialog] on expanded widths,
 * mirroring the same adaptive switch used by `AddToJournalPicker`. The list shows every saved
 * [Place.UserDefined] plus a "No place" row at the top so the user can clear the selection.
 *
 * @param availablePlaces the user's saved places, typically from `ObserveUserPlacesUseCase`.
 * @param selectedPlaceId the currently linked place id, or `null` when no place is linked.
 * @param onPlaceSelected invoked when the user picks a place (or "No place"). The picker
 *   dismisses itself afterwards.
 * @param onDismiss invoked when the user dismisses the picker without choosing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventPlacePicker(
    availablePlaces: List<Place.UserDefined>,
    selectedPlaceId: Uuid?,
    onPlaceSelected: (Uuid?) -> Unit,
    onDismiss: () -> Unit,
) {
    val isExpanded =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND)

    @StaticBranch(StaticBranchReason.LayoutStructure)
    if (isExpanded) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.event_detail_choose_place), modifier = Modifier.headingText()) },
            text = {
                PlacePickerContent(
                    availablePlaces = availablePlaces,
                    selectedPlaceId = selectedPlaceId,
                    onPlaceSelected = { picked ->
                        onPlaceSelected(picked)
                        onDismiss()
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(UiRes.string.common_done)) }
            },
        )
    } else {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        PlatformSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
        ) {
            Column(modifier = Modifier.padding(bottom = Spacing.lg)) {
                Text(
                    text = stringResource(Res.string.event_detail_choose_place),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.headingText().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                )
                PlacePickerContent(
                    availablePlaces = availablePlaces,
                    selectedPlaceId = selectedPlaceId,
                    onPlaceSelected = { picked ->
                        onPlaceSelected(picked)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun PlacePickerContent(
    availablePlaces: List<Place.UserDefined>,
    selectedPlaceId: Uuid?,
    onPlaceSelected: (Uuid?) -> Unit,
) {
    ContentSwap(
        targetState = availablePlaces,
        contentKey = { it.isEmpty() },
    ) { places ->
        if (places.isEmpty()) {
            Text(
                text = stringResource(Res.string.event_place_picker_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(Spacing.lg),
            )
        } else {
            PlacePickerList(
                availablePlaces = places,
                selectedPlaceId = selectedPlaceId,
                onPlaceSelected = onPlaceSelected,
            )
        }
    }
}

@Composable
private fun PlacePickerList(
    availablePlaces: List<Place.UserDefined>,
    selectedPlaceId: Uuid?,
    onPlaceSelected: (Uuid?) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        item("none") {
            ClassicListItem(
                headlineContent = { Text(stringResource(Res.string.event_place_picker_no_place)) },
                leadingContent = {
                    RadioButton(
                        selected = selectedPlaceId == null,
                        onClick = { onPlaceSelected(null) },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(availablePlaces, key = { it.id }) { place ->
            ClassicListItem(
                headlineContent = { Text(place.displayName) },
                supportingContent =
                    place.description?.let { description ->
                        { Text(description) }
                    },
                leadingContent = {
                    RadioButton(
                        selected = selectedPlaceId == place.id,
                        onClick = { onPlaceSelected(place.id) },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
