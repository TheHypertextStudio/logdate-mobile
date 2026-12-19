package app.logdate.feature.core.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.events.LinkNoteToEventUseCase
import app.logdate.client.domain.timeline.GetJournalMembershipUseCase
import app.logdate.client.domain.timeline.TimelineDay
import app.logdate.client.domain.timeline.TimelineDayBuilder
import app.logdate.client.domain.timeline.TimelineSummaryUnavailableReason
import app.logdate.client.repository.events.EventRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.shared.model.Event
import app.logdate.ui.audio.TranscriptionState
import app.logdate.ui.navigation.RouteLoad
import app.logdate.ui.timeline.TimelineDayUiState
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * One opened day. It reads only that day's notes and the events around them, so opening a day no
 * longer starts a second copy of the whole home timeline. The day shows its notes straight away
 * and fills in its summary, people and places once they are ready.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TimelineDayViewModel(
    private val date: LocalDate,
    notesRepository: JournalNotesRepository,
    eventRepository: EventRepository,
    private val buildDay: TimelineDayBuilder,
    getJournalMembership: GetJournalMembershipUseCase,
    private val linkNoteToEvent: LinkNoteToEventUseCase,
    transcriptionRepository: TranscriptionRepository,
    eventsEnabled: Flow<Boolean>,
    workContext: CoroutineContext = Dispatchers.Default,
) : ViewModel() {
    private val transcriptions = TimelineTranscriptions(transcriptionRepository, viewModelScope)

    val transcriptionState: StateFlow<TranscriptionState> = transcriptions.state

    private val notes = notesRepository.observeNotesForDay(date).distinctUntilChanged()

    private val day: Flow<TimelineDay> =
        combine(notes, eventRepository.observeAllEvents()) { dayNotes, events -> dayNotes to events }
            .distinctUntilChanged()
            .flatMapLatest { (dayNotes, events) -> enrichedDay(dayNotes, events) }

    private val membership =
        notes
            .map { dayNotes -> dayNotes.mapTo(HashSet(), JournalNote::uid) }
            .distinctUntilChanged()
            .flatMapLatest(getJournalMembership::invoke)

    val uiState: StateFlow<RouteLoad<TimelineDayUiState>> =
        combine(day, membership, eventsEnabled) { timelineDay, members, eventsOn ->
            RouteLoad.Ready(timelineDay.toHomeTimelineUiState(membershipMap = members, eventsEnabled = eventsOn))
        }.flowOn(workContext)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), RouteLoad.Loading)

    /** The day from its notes at once, then the summarised day; a failed summary keeps the notes. */
    private fun enrichedDay(
        dayNotes: List<JournalNote>,
        events: List<Event>,
    ): Flow<TimelineDay> =
        flow {
            val plain = plainDay(date, dayNotes)
            emit(plain)
            if (dayNotes.isEmpty()) return@flow
            val enriched =
                try {
                    buildDay(date, dayNotes, events.overlapping(dayNotes))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Napier.w("Could not summarise $date", error)
                    null
                }
            enriched?.let { emit(it) }
        }

    fun updateVisibleAudioNoteIds(noteIds: Set<Uuid>) = transcriptions.updateVisibleAudioNoteIds(noteIds)

    /** Links a note dropped on an event; the payload is text, so ids that do not parse are ignored. */
    fun attachNoteToEvent(
        noteIdString: String,
        eventIdString: String,
    ) {
        val noteId = runCatching { Uuid.parse(noteIdString) }.getOrNull() ?: return
        val eventId = runCatching { Uuid.parse(eventIdString) }.getOrNull() ?: return
        viewModelScope.launch {
            linkNoteToEvent(eventId = eventId, noteId = noteId)
                .onFailure { Napier.w("Failed to attach note $noteId to event $eventId via drag", it) }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** A day built from its notes alone, before or without a summary. */
internal fun plainDay(
    date: LocalDate,
    notes: List<JournalNote>,
): TimelineDay {
    val zone = TimeZone.currentSystemDefault()
    return TimelineDay(
        start = date.atStartOfDayIn(zone),
        end = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone),
        tldr = "",
        date = date,
        entries = notes.sortedByDescending(JournalNote::creationTimestamp),
        summaryUnavailableReason = TimelineSummaryUnavailableReason.UNAVAILABLE,
    )
}

private fun List<Event>.overlapping(entries: List<JournalNote>): List<Event> {
    if (entries.isEmpty()) return emptyList()
    val dayStart = entries.minOf { it.creationTimestamp }
    val dayEnd = entries.maxOf { it.creationTimestamp }
    return filter { event -> event.startTime < dayEnd && (event.endTime ?: event.startTime) >= dayStart }
}
