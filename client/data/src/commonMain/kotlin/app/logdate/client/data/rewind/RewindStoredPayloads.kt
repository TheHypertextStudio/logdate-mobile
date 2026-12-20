package app.logdate.client.data.rewind

import app.logdate.shared.model.ActivityType
import app.logdate.shared.model.DatedExcerpt
import app.logdate.shared.model.HighlightedQuote
import app.logdate.shared.model.LocationSummary
import app.logdate.shared.model.MapPoint
import app.logdate.shared.model.PeriodBucket
import app.logdate.shared.model.ReflectionPrompt
import app.logdate.shared.model.RewindMetadata
import app.logdate.shared.model.RewindSocialPreset
import app.logdate.shared.model.TopListKind
import app.logdate.shared.model.WeatherContext
import kotlinx.serialization.Serializable

// Stored shapes for Rewind panels and metadata. They are kept apart from the repository so the
// repository holds only persistence logic.

@Serializable
internal data class NarrativeContextPayload(
    val contextText: String,
    val backgroundImage: String?,
    val dateRangeLabel: String? = null,
    val excerpts: List<DatedExcerpt> = emptyList(),
    val tally: List<String> = emptyList(),
)

@Serializable
internal data class PeriodBreakdownPayload(
    val heading: String,
    val subtitle: String? = null,
    val buckets: List<PeriodBucket> = emptyList(),
)

@Serializable
internal data class MediaGroupPayload(
    val caption: String? = null,
    val items: List<SerializableMediaGroupItem> = emptyList(),
)

@Serializable
internal data class SerializableMediaGroupItem(
    val sourceId: String,
    val uri: String,
    val dateLabel: String,
    val placeLabel: String? = null,
    val title: String? = null,
    val quote: String? = null,
    val originalBody: String? = null,
)

@Serializable
internal data class TransitionPayload(
    val transitionText: String,
)

@Serializable
internal data class MapPanelPayload(
    val locationPath: List<MapPoint>,
)

@Serializable
internal data class WeatherPanelPayload(
    val weather: WeatherContext,
)

@Serializable
internal data class PersonalityCardPayload(
    val photoCount: Int,
    val textNoteCount: Int,
    val distinctLocations: Int,
    val distinctPeople: Int,
    val newPlaces: Int,
    val dominantActivity: ActivityType,
    val audioNoteCount: Int = 0,
)

@Serializable
internal data class AudioNotePayload(
    val uri: String,
    val durationMs: Long,
    val transcriptionText: String?,
    val caption: String?,
)

@Serializable
internal data class TopListPayload(
    val kind: TopListKind,
    val items: List<SerializableTopListItem>,
)

@Serializable
internal data class SerializableTopListItem(
    val label: String,
    val subtitle: String?,
    val count: Int?,
    val sourceId: String?,
    val detail: String? = null,
    val mediaUri: String? = null,
)

@Serializable
internal data class SerializableRewindMetadata(
    val detectedActivities: List<String>,
    val locationSummary: SerializableLocationSummary?,
    val milestones: List<String>,
    val peopleHighlighted: List<String>,
    val reflectionPrompts: List<ReflectionPrompt> = emptyList(),
    val highlightedQuotes: List<HighlightedQuote> = emptyList(),
    val weatherContext: WeatherContext? = null,
    val locationPath: List<MapPoint> = emptyList(),
    val panelOrder: List<String> = emptyList(),
    val hiddenSourceIds: List<String> = emptyList(),
    val closingNote: String? = null,
    val socialPreset: RewindSocialPreset = RewindSocialPreset.STANDARD,
    val hasDomainMetadata: Boolean = true,
) {
    fun toDomainModel(): RewindMetadata =
        RewindMetadata(
            detectedActivities =
                detectedActivities.mapNotNull { name ->
                    runCatching { ActivityType.valueOf(name) }.getOrNull()
                },
            locationSummary =
                locationSummary?.let {
                    LocationSummary(
                        distinctLocations = it.distinctLocations,
                        newPlaces = it.newPlaces,
                        primaryLocation = it.primaryLocation.orEmpty(),
                    )
                } ?: LocationSummary.EMPTY,
            milestones = milestones,
            peopleHighlighted = peopleHighlighted,
            reflectionPrompts = reflectionPrompts,
            highlightedQuotes = highlightedQuotes,
            weatherContext = weatherContext,
            locationPath = locationPath,
        )

    companion object {
        fun fromDomainModel(metadata: RewindMetadata): SerializableRewindMetadata =
            SerializableRewindMetadata(
                detectedActivities = metadata.detectedActivities.map { it.name },
                locationSummary =
                    metadata.locationSummary
                        .takeIf { it.hasLocations }
                        ?.let {
                            SerializableLocationSummary(
                                distinctLocations = it.distinctLocations,
                                newPlaces = it.newPlaces,
                                primaryLocation = it.primaryLocation.ifBlank { null },
                            )
                        },
                milestones = metadata.milestones,
                peopleHighlighted = metadata.peopleHighlighted,
                reflectionPrompts = metadata.reflectionPrompts,
                highlightedQuotes = metadata.highlightedQuotes,
                weatherContext = metadata.weatherContext,
                locationPath = metadata.locationPath,
            )
    }
}

@Serializable
internal data class SerializableLocationSummary(
    val distinctLocations: Int,
    val newPlaces: Int,
    val primaryLocation: String?,
)
