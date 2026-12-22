package app.logdate.shared.model

import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Content contained in a Rewind.
 *
 * This is designed to be extensible to accommodate different types of content
 * that might be included in Rewinds in the future.
 */
sealed class RewindContent {
    /**
     * Timestamp when this content was created.
     */
    abstract val timestamp: Instant

    /**
     * Identifier of the original content source.
     */
    abstract val sourceId: Uuid

    /**
     * Significance score (0-100) indicating how meaningful this content is.
     *
     * Higher scores indicate more emotionally significant or important content.
     * Scores are calculated based on multiple signals including:
     * - Text depth and emotional language
     * - People mentions and relationships
     * - Media richness and clustering
     * - Temporal patterns and novelty
     *
     * Zero for content that hasn't been scored.
     */
    open val significanceScore: Float = 0f

    /**
     * A text note in a Rewind.
     */
    data class TextNote(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val content: String,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * An image in a Rewind.
     */
    data class Image(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val uri: String,
        val caption: String = "",
        override val significanceScore: Float = 0f,
        /** What it shows, in the person's own words, for people who can't see it. */
        val altText: String = "",
    ) : RewindContent()

    /**
     * A video in a Rewind.
     */
    data class Video(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val uri: String,
        val caption: String = "",
        val duration: Duration,
        override val significanceScore: Float = 0f,
        /** What it shows, in the person's own words, for people who can't see it. */
        val altText: String = "",
    ) : RewindContent()

    /**
     * An audio journal entry in a Rewind.
     *
     * [transcript] is [Transcript.Pending] when the transcript wasn't ready by the time this
     * Rewind generated — transcription is eventual, not guaranteed. The panel this
     * renders as must not assume transcript text exists; playback (via [uri]) always
     * does.
     */
    data class AudioNote(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val uri: String,
        val durationMs: Long,
        val transcript: Transcript = Transcript.Pending,
        val caption: String = "",
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Narrative context panel - sets the scene and tells what the week was about.
     *
     * Example: "You finally made it to the California coast"
     * Example: "This week was rough - work deadlines and personal stress converged"
     *
     * These panels provide CONTEXT and MEANING, not just content display.
     */
    data class NarrativeContext(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val contextText: String,
        val backgroundImage: String = "",
        val dateRangeLabel: String = "",
        val excerpts: List<DatedExcerpt> = emptyList(),
        val tally: List<String> = emptyList(),
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Transition panel - connects story beats and explains thematic shifts.
     *
     * Example: "But evenings shifted to culinary adventures"
     * Example: "Meanwhile, gaming became the escape you needed"
     *
     * These panels create narrative flow by explaining HOW moments connect.
     */
    data class Transition(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val transitionText: String,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Map panel - visualizes the period's location path as a polyline on a map.
     *
     * Rendered when the period has enough distinct points to read as movement
     * (the sequencer decides; today's threshold is ≥3 points spanning ≥1km).
     */
    data class MapPanel(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val locationPath: List<MapPoint>,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Weather panel - atmospheric context for the period (sunny / rainy / snowy / mixed)
     * plus average / max / min temperature and precipitation totals.
     */
    data class WeatherPanel(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val weather: WeatherContext,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Personality card - the Wrapped-style insight panel.
     *
     * Surfaces counts ("12 photos, 8 entries, 3 new places") plus the dominant
     * activity for the period ("Your week was mostly TRAVEL"). The renderer uses bold
     * typography to make this the visual peak of the Rewind.
     */
    data class PersonalityCard(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val stats: WeekStatsSnapshot,
        val dominantActivity: ActivityType,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Top-N list card - the Wrapped staple: "Top 3 people", "Top places", "Top quotes".
     *
     * One panel per [kind] — the sequencer emits a list when the underlying data has
     * enough items to be interesting (≥2 distinct people for PEOPLE, etc.).
     */
    data class TopList(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val kind: TopListKind,
        val items: List<TopListEntry>,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * Interactive breakdown across ordered sub-periods (days of a week, days of a trip, or
     * months of a year) showing real counts, a concise summary, and a verbatim quote per bucket.
     */
    data class PeriodBreakdown(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val heading: String,
        val subtitle: String = "",
        val buckets: List<PeriodBucket>,
        override val significanceScore: Float = 0f,
    ) : RewindContent()

    /**
     * A paired set of captured photographs (e.g. a diptych comparing two related moments).
     */
    data class MediaGroup(
        override val timestamp: Instant,
        override val sourceId: Uuid,
        val caption: String = "",
        val items: List<MediaGroupItem>,
        override val significanceScore: Float = 0f,
    ) : RewindContent()
}

/**
 * Availability state of an audio note transcript.
 */
sealed interface Transcript {
    val textOrEmpty: String
        get() = ""

    data object Pending : Transcript

    data class Available(
        val text: String,
    ) : Transcript {
        override val textOrEmpty: String
            get() = text
    }

    companion object {
        fun fromRaw(raw: String?): Transcript = if (raw.isNullOrBlank()) Pending else Available(raw)
    }
}

/**
 * One dated entry excerpt displayed inline on a story beat panel.
 */
@Serializable
data class DatedExcerpt(
    val dateLabel: String,
    val timeLabel: String = "",
    val placeLabel: String = "",
    val text: String,
)

/**
 * One sub-period column and detail summary inside a [RewindContent.PeriodBreakdown] panel.
 */
@Serializable
data class PeriodBucket(
    val shortLabel: String,
    val label: String,
    val title: String,
    val summary: String,
    val quote: String = "",
    val entryCount: Int = 0,
    val photoCount: Int = 0,
    val audioCount: Int = 0,
    val colorSeed: Int = 0,
)

/**
 * One photograph print inside a [RewindContent.MediaGroup] panel.
 */
data class MediaGroupItem(
    val sourceId: Uuid,
    val uri: String,
    val dateLabel: String,
    val placeLabel: String = "",
    val title: String = "",
    val quote: String = "",
    val originalBody: String = "",
    /** What it shows, in the person's own words, for people who can't see it. */
    val altText: String = "",
)

/**
 * Category of a [RewindContent.TopList].
 */
enum class TopListKind {
    PEOPLE,
    PLACES,
    QUOTES,
}

/**
 * Optional deep-link source for a [TopListEntry].
 */
sealed interface TopListEntrySource {
    data object None : TopListEntrySource

    data class Linked(
        val sourceId: Uuid,
    ) : TopListEntrySource
}

/**
 * One row in a [RewindContent.TopList].
 */
sealed interface TopListEntry {
    val label: String
    val supportingLabel: String
        get() = ""
    val detail: String
        get() = ""
    val source: TopListEntrySource
        get() = TopListEntrySource.None
    val mediaUri: String
        get() = ""

    data class Person(
        override val label: String,
        val count: Int = 0,
        val subtitle: String = "",
        override val detail: String = "",
        override val source: TopListEntrySource = TopListEntrySource.None,
        override val mediaUri: String = "",
    ) : TopListEntry {
        override val supportingLabel: String
            get() = subtitle.ifBlank { if (count > 0) count.toString() else "" }
    }

    data class Place(
        override val label: String,
        val count: Int = 0,
        val subtitle: String = "",
        override val detail: String = "",
        override val source: TopListEntrySource = TopListEntrySource.None,
        override val mediaUri: String = "",
    ) : TopListEntry {
        override val supportingLabel: String
            get() = subtitle.ifBlank { if (count > 0) count.toString() else "" }
    }

    data class Quote(
        override val label: String,
        val subtitle: String = "",
        override val detail: String = "",
        override val source: TopListEntrySource = TopListEntrySource.None,
    ) : TopListEntry {
        override val supportingLabel: String
            get() = subtitle
    }
}

/**
 * Bag of headline numbers for a [RewindContent.PersonalityCard].
 *
 * Populated locally on every Rewind regardless of tier — these counts are always
 * derivable from the period's content without an LLM call.
 */
data class WeekStatsSnapshot(
    val photoCount: Int,
    val textNoteCount: Int,
    val distinctLocations: Int,
    val distinctPeople: Int,
    val newPlaces: Int = 0,
    val audioNoteCount: Int = 0,
)
