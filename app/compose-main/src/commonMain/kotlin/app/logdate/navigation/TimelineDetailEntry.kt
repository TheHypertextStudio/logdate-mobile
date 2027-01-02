@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.main.TimelineDayViewModel
import app.logdate.feature.events.navigation.EventDetailRoute
import app.logdate.feature.journals.navigation.navigateToNoteDetail
import app.logdate.feature.postcards.ui.DayCanvases
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.RouteContent
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.timeline.ImageNoteUiState
import kotlinx.datetime.LocalDate
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/**
 * One opened day: its own [TimelineDayViewModel] reads that day alone and feeds the shared
 * `TimelineDayDetailPanel`, so opening a day never starts a second home timeline.
 */
@Composable
internal fun TimelineDetailEntry(
    date: LocalDate,
    scrollToEntryId: String?,
    onClose: () -> Unit,
    onOpenLocations: (() -> Unit)?,
    onOpenEvent: (eventId: String) -> Unit,
    onOpenNote: (Uuid) -> Unit,
    /** Opens carousels and makes new ones, or null while they are turned off. */
    canvases: CanvasNavigation? = null,
) {
    val viewModel: TimelineDayViewModel =
        koinViewModel(key = "timeline-day-$date", parameters = { parametersOf(date) })
    val load by viewModel.uiState.collectAsState()
    val transcriptionState by viewModel.transcriptionState.collectAsState()
    // The bounds wrap the loading state too, so the day grows from the timeline before its
    // entries have been read.
    Box(Modifier.fillMaxSize().openedPageBounds(TransitionKeys.timelineDayTransition(date))) {
        RouteContent(load = load, route = "TimelineDetail", onBack = onClose) { selected ->
            LaunchedEffect(selected) {
                viewModel.updateVisibleAudioNoteIds(
                    selected.notes
                        .filterIsInstance<app.logdate.ui.timeline.AudioNoteUiState>()
                        .map { note -> note.noteId }
                        .toSet(),
                )
            }
            app.logdate.ui.audio.TranscriptionProvider(transcriptionState) {
                app.logdate.feature.timeline.ui.details.TimelineDayDetailPanel(
                    uiState = selected,
                    scrollToEntryId = scrollToEntryId,
                    onExit = onClose,
                    onOpenEvent = onOpenEvent,
                    onAttachNoteToEvent = viewModel::attachNoteToEvent,
                    onOpenLocations = onOpenLocations,
                    onNoteClick = onOpenNote,
                    onMakeCarousel =
                        canvases
                            ?.takeIf { selected.notes.any { note -> note is ImageNoteUiState } }
                            ?.let { { it.makeFromDay(date) } },
                    madeFromDay = canvases?.let { { DayCanvases(day = date, onOpen = it.open) } },
                )
            }
        }
    }
}

internal fun EntryProviderScope<NavKey>.timelineDetailEntry(
    backStack: MutableList<NavKey>,
    placesEnabled: Boolean?,
    canvases: CanvasNavigation?,
) {
    taggedEntry<TimelineDetailRoute>(
        metadata = ActivityPresentation.Detail("timeline").asMetadata(),
    ) { route ->
        TimelineDetailEntry(
            date = LocalDate.parse(route.dateIso),
            scrollToEntryId = route.entryId,
            onClose = { backStack.goBack() },
            onOpenLocations =
                placesLocationAction(placesEnabled, backStack, LocalDate.parse(route.dateIso)),
            onOpenEvent = { backStack.add(EventDetailRoute(it)) },
            onOpenNote = { backStack.navigateToNoteDetail(it) },
            canvases = canvases,
        )
    }
}
