package app.logdate.ui.timeline

import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.repository.journals.CaptureActivity
import app.logdate.client.repository.moments.MarkedMoment
import app.logdate.shared.model.Event
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.location.PlaceUiState
import app.logdate.ui.profiles.PersonUiState
import app.logdate.util.now
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class HomeTimelineUiState(
    val items: List<TimelineDayUiState> = emptyList(),
    val selectedItem: TimelineDaySelection = TimelineDaySelection.NotSelected,
    val selectedDay: TimelineDayUiState? = null,
    val showEmptyState: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMoreOlderContent: Boolean = false,
    val appendError: String? = null,
    val loadingState: TimelineLoadingState = TimelineLoadingState.Loaded,
    val timelineSuggestion: TimelineSuggestionBlock? = null,
    val snackbarMessage: String? = null,
)

data class TimelineDayUiState(
    val summary: String,
    val supportingSummary: String? = null,
    val date: LocalDate = LocalDate.now(),
    val people: List<PersonUiState> = emptyList(),
    val events: List<DayEventUiState> = emptyList(),
    val placesVisited: List<PlaceUiState> = emptyList(),
    val mediaUris: List<MediaObjectUiState> = emptyList(),
    val notes: List<NoteUiState> = emptyList(),
    val layout: TimelineDayCardLayout = TimelineDayCardLayout.STORY_LED,
    val isLoadingSummary: Boolean = false,
    val isLoadingPeople: Boolean = false,
    // Semantic Timeline fields
    val moments: List<MomentUiState> = emptyList(),
    val dayPresentation: DayPresentation = DayPresentation.FLOWING,
    /** Shown in the summary section in place of [summary] when the day has none. */
    val summaryNotice: StringResource? = null,
)

/**
 * UI representation of an [app.logdate.shared.model.Event] surfaced in a timeline day.
 */
data class DayEventUiState(
    val eventId: String,
    val title: String,
    val description: String? = null,
    val start: Instant,
    val end: Instant? = null,
    val coverImageUri: String? = null,
)

fun Event.toDayEventUiState(): DayEventUiState =
    DayEventUiState(
        eventId = id.toString(),
        title = title,
        description = description,
        start = startTime,
        end = endTime,
        coverImageUri = coverImageUri,
    )

enum class TimelineDayCardLayout {
    MEDIA_LED,
    VOICE_LED,
    PLACE_LED,
    STORY_LED,
}

data class TimelineMediaItemUiState(
    val uri: String,
    val isVideo: Boolean = false,
    /** The person's own words about the media, read aloud by screen readers. */
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val capturedAt: Instant? = null,
)

// region Semantic Timeline (moment-based)

/**
 * Presentation mode for a day in the Semantic Timeline.
 */
enum class DayPresentation {
    /** Moments flow inline with contextual labels as dividers. */
    FLOWING,

    /** Moments are distinct card surfaces (for birthdays, Rewinds, high-activity days). */
    STACKED,
}

/**
 * A single moment within a day — a semantically coherent experience.
 */
data class MomentUiState(
    val id: String,
    /**
     * Contextual label: "At Houndstooth Coffee", "That evening", "Morning run".
     */
    val label: String,
    /**
     * Classified daylight period for this moment.
     */
    val timeOfDay: DaylightPeriod? = null,
    /**
     * Best text snippet for this moment, truncated.
     */
    val textSnippet: String? = null,
    val textNoteId: Uuid? = null,
    /**
     * Photos and videos in this moment.
     */
    val media: List<MomentMediaUiState> = emptyList(),
    /**
     * Audio recording in this moment, if any.
     */
    val audio: MomentAudioUiState? = null,
    /**
     * Places associated with this moment.
     */
    val places: List<PlaceUiState> = emptyList(),
    /**
     * People mentioned in this moment, with avatar and identity info.
     */
    val people: List<PersonUiState> = emptyList(),
    /**
     * Whether this is the hero (most significant) moment in the day.
     */
    val isHero: Boolean = false,
    /**
     * Whether every note behind this moment was captured on the watch.
     */
    val capturedOnWatch: Boolean = false,
    /** What the person was doing, when every note behind this moment records the same activity. */
    val capturedDuring: CaptureActivity? = null,
    val capturedAt: Instant? = null,
    /** A retained memory anchor awaiting content, presented in the same chronological sequence. */
    val pendingMark: MarkedMoment? = null,
    /**
     * Place that names the moment when [label] is blank, shown as "At <place>".
     */
    val labelPlaceName: String? = null,
    val handwriting: List<HandwritingNoteUiState> = emptyList(),
    val sourceNoteIds: Set<Uuid> = emptySet(),
)

data class MomentMediaUiState(
    val uri: String,
    val isVideo: Boolean = false,
    val noteId: Uuid? = null,
    /** The person's own words about the media, read aloud by screen readers. */
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val capturedAt: Instant? = null,
) {
    fun toMediaItem(): TimelineMediaItemUiState =
        TimelineMediaItemUiState(uri = uri, isVideo = isVideo, caption = caption, altText = altText, capturedAt = capturedAt)
}

data class MomentAudioUiState(
    val uri: String,
    val durationMs: Long = 0,
    /**
     * Transcript text if available. When present, this is the primary
     * content and the audio player becomes secondary.
     */
    val transcript: String? = null,
    /**
     * The note ID for this audio, used to look up transcription state.
     */
    val noteId: Uuid? = null,
    /**
     * When the recording was made, used to render its time and to derive its palette.
     * Falls back to the moment's classified time of day when absent.
     */
    val recordedAt: Instant? = null,
)

// endregion

enum class TimelineLoadingState {
    /** Initial state - show skeleton UI immediately */
    InitialLoading,

    /** Loading content - show placeholders with shimmer */
    LoadingContent,

    /** Fully loaded */
    Loaded,

    /** Error state */
    Error,
}

val DEMO_PEOPLE =
    listOf(
        PersonUiState(Uuid.random(), "Jamie"),
        PersonUiState(Uuid.random(), "Alice"),
    )

sealed interface NoteUiState {
    val noteId: Uuid
    val journals: List<JournalBadgeUiState>

    /** Whether this note was captured on the watch. */
    val capturedOnWatch: Boolean

    /** What the person was doing when they captured this note, or null when it was not recorded. */
    val capturedDuring: CaptureActivity?
}

data class HandwritingNoteUiState(
    override val noteId: Uuid,
    val document: app.logdate.shared.model.HandwritingDocument,
    val timestamp: Instant,
    override val journals: List<JournalBadgeUiState> = emptyList(),
    override val capturedOnWatch: Boolean = false,
    val unreadable: Boolean = false,
    override val capturedDuring: CaptureActivity? = null,
) : NoteUiState

data class TextNoteUiState(
    override val noteId: Uuid,
    val text: String,
    val timestamp: Instant,
    override val journals: List<JournalBadgeUiState> = emptyList(),
    override val capturedOnWatch: Boolean = false,
    override val capturedDuring: CaptureActivity? = null,
) : NoteUiState

data class ImageNoteUiState(
    override val noteId: Uuid,
    val uri: String,
    val timestamp: Instant,
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val presentation: PhotoPresentation = PhotoPresentation.EdgeToEdge,
    override val journals: List<JournalBadgeUiState> = emptyList(),
    override val capturedOnWatch: Boolean = false,
    override val capturedDuring: CaptureActivity? = null,
) : NoteUiState

data class AudioNoteUiState(
    override val noteId: Uuid,
    val uri: String,
    val timestamp: Instant,
    val duration: Long = 0, // Duration in milliseconds
    override val journals: List<JournalBadgeUiState> = emptyList(),
    override val capturedOnWatch: Boolean = false,
    override val capturedDuring: CaptureActivity? = null,
) : NoteUiState

data class VideoNoteUiState(
    override val noteId: Uuid,
    val uri: String,
    val timestamp: Instant,
    val thumbnailUri: String? = null,
    val duration: Long = 0, // Duration in milliseconds
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val presentation: PhotoPresentation = PhotoPresentation.EdgeToEdge,
    override val journals: List<JournalBadgeUiState> = emptyList(),
    override val capturedOnWatch: Boolean = false,
    override val capturedDuring: CaptureActivity? = null,
) : NoteUiState

data class JournalBadgeUiState(
    val journalId: Uuid,
    val title: String,
)
