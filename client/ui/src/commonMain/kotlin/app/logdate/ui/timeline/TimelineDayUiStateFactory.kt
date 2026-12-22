package app.logdate.ui.timeline

import app.logdate.client.repository.moments.MarkedMoment
import app.logdate.ui.location.PlaceUiState
import app.logdate.ui.profiles.PersonUiState
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant

private const val STACKED_MOMENT_THRESHOLD = 5
private const val STACKED_NOTE_THRESHOLD = 10

/**
 * Creates a [TimelineDayUiState] for the Semantic Timeline.
 *
 * Moments are the sole content. The [moments] parameter should already be mapped to
 * [MomentUiState] by the caller (typically the ViewModel, which has access to domain types).
 *
 * When the caller has no moments to supply — moment inference returns nothing for a day
 * without entries — a single unlabeled moment is synthesized from the day's notes and places
 * so that the timeline has exactly one way to render a day.
 *
 * [summaryNotice] is shown in the day's summary section when [summary] is empty because no
 * summary could be made. It never becomes the list's supporting summary.
 */
fun createSemanticTimelineDayUiState(
    summary: String,
    date: LocalDate,
    moments: List<MomentUiState>,
    people: List<PersonUiState> = emptyList(),
    notes: List<NoteUiState> = emptyList(),
    placesVisited: List<PlaceUiState> = emptyList(),
    events: List<DayEventUiState> = emptyList(),
    isBirthday: Boolean = false,
    isLoadingSummary: Boolean = false,
    isLoadingPeople: Boolean = false,
    pendingMarks: List<MarkedMoment> = emptyList(),
    summaryNotice: StringResource? = null,
): TimelineDayUiState {
    val sortedNotes = notes.sortedByDescending { note -> note.timestamp() }
    val visuals = sortedNotes.visualNotes()
    val visualMedia =
        visuals.map { visual ->
            MediaObjectUiState(
                uid = visual.uri,
                uri = visual.uri,
            )
        }

    val resolvedMoments =
        integratePendingMoments(
            moments.ifEmpty { listOfNotNull(synthesizeMoment(date, sortedNotes, placesVisited)) },
            pendingMarks,
        )

    val dayPresentation =
        when {
            isBirthday -> DayPresentation.STACKED
            resolvedMoments.size >= STACKED_MOMENT_THRESHOLD -> DayPresentation.STACKED
            sortedNotes.size >= STACKED_NOTE_THRESHOLD -> DayPresentation.STACKED
            else -> DayPresentation.FLOWING
        }

    return TimelineDayUiState(
        summary = summary,
        supportingSummary = summary.ifEmpty { null },
        summaryNotice = summaryNotice,
        date = date,
        people = people,
        events = events,
        placesVisited = placesVisited,
        mediaUris = visualMedia,
        notes = sortedNotes,
        layout = resolvedMoments.toDayCardLayout(placesVisited),
        moments = resolvedMoments,
        dayPresentation = dayPresentation,
        isLoadingSummary = isLoadingSummary,
        isLoadingPeople = isLoadingPeople,
    )
}

/**
 * Picks the accent treatment for a day from what that day actually held, so a run of days
 * reads as varied rather than uniform. Priority matches the order a day is most recognizable
 * by: what it looked like, then what it sounded like, then where it happened.
 */
private fun List<MomentUiState>.toDayCardLayout(placesVisited: List<PlaceUiState>): TimelineDayCardLayout =
    when {
        any { moment -> moment.media.isNotEmpty() } -> TimelineDayCardLayout.MEDIA_LED
        any { moment -> moment.audio != null } -> TimelineDayCardLayout.VOICE_LED
        placesVisited.size >= 2 -> TimelineDayCardLayout.PLACE_LED
        else -> TimelineDayCardLayout.STORY_LED
    }

/**
 * Builds a single moment out of a day's raw notes for days that moment inference could not
 * describe. Carries no label: there is no inferred context to report, and a label naming the
 * medium would say only what the content already shows.
 */
internal fun synthesizeMoment(
    date: LocalDate,
    sortedNotes: List<NoteUiState>,
    placesVisited: List<PlaceUiState>,
): MomentUiState? {
    if (sortedNotes.isEmpty() && placesVisited.isEmpty()) {
        return null
    }

    val audioNote = sortedNotes.filterIsInstance<AudioNoteUiState>().firstOrNull()

    return MomentUiState(
        id = "synthesized-$date",
        sourceNoteIds = sortedNotes.map { it.noteId }.toSet(),
        capturedAt = sortedNotes.minOfOrNull { it.timestamp() },
        label = "",
        textSnippet =
            sortedNotes
                .filterIsInstance<TextNoteUiState>()
                .firstOrNull()
                ?.text
                ?.toSnippet(),
        textNoteId = sortedNotes.filterIsInstance<TextNoteUiState>().firstOrNull()?.noteId,
        media =
            sortedNotes.visualNotes().map { visual ->
                MomentMediaUiState(
                    uri = visual.uri,
                    isVideo = visual.isVideo,
                    noteId = visual.noteId,
                    caption = visual.caption,
                    altText = visual.altText,
                    capturedAt = visual.timestamp,
                )
            },
        audio =
            audioNote?.let { note ->
                MomentAudioUiState(
                    uri = note.uri,
                    durationMs = note.duration,
                    noteId = note.noteId,
                    recordedAt = note.timestamp,
                )
            },
        places = placesVisited,
        handwriting = sortedNotes.filterIsInstance<HandwritingNoteUiState>(),
        isHero = true,
        capturedOnWatch = sortedNotes.isNotEmpty() && sortedNotes.all { it.capturedOnWatch },
        capturedDuring = sortedNotes.map { it.capturedDuring }.distinct().singleOrNull(),
    )
}

private fun NoteUiState.timestamp(): Instant =
    when (this) {
        is AudioNoteUiState -> timestamp
        is ImageNoteUiState -> timestamp
        is TextNoteUiState -> timestamp
        is HandwritingNoteUiState -> timestamp
        is VideoNoteUiState -> timestamp
    }

private fun String.toSnippet(): String =
    trim()
        .replace('\n', ' ')
        .let { value ->
            if (value.length <= 140) {
                value
            } else {
                value.take(137).trimEnd() + "..."
            }
        }

private data class VisualNoteUiState(
    val noteId: kotlin.uuid.Uuid,
    val uri: String,
    val timestamp: Instant,
    val isVideo: Boolean,
    val caption: String,
    val altText: String,
)

private val ImageNoteUiState.asVisual: VisualNoteUiState
    get() =
        VisualNoteUiState(
            noteId = noteId,
            uri = uri,
            timestamp = timestamp,
            isVideo = false,
            caption = caption,
            altText = altText,
        )

private val VideoNoteUiState.asVisual: VisualNoteUiState
    get() =
        VisualNoteUiState(
            noteId = noteId,
            uri = thumbnailUri ?: uri,
            timestamp = timestamp,
            isVideo = true,
            caption = caption,
            altText = altText,
        )

private fun List<NoteUiState>.visualNotes(): List<VisualNoteUiState> =
    buildList {
        this@visualNotes.forEach { note ->
            when (note) {
                is ImageNoteUiState -> add(note.asVisual)
                is VideoNoteUiState -> add(note.asVisual)
                else -> Unit
            }
        }
    }
