package app.logdate.client.data.rewind

import app.logdate.client.database.dao.rewind.CachedRewindDao
import app.logdate.client.database.entities.rewind.RewindEntity
import app.logdate.client.database.entities.rewind.RewindImageContentEntity
import app.logdate.client.database.entities.rewind.RewindTextContentEntity
import app.logdate.client.database.entities.rewind.RewindVideoContentEntity
import app.logdate.client.media.storage.MediaClaimFence
import app.logdate.client.repository.rewind.RewindRepository
import app.logdate.client.util.platformDataDispatcher
import app.logdate.shared.model.ActivityType
import app.logdate.shared.model.DatedExcerpt
import app.logdate.shared.model.HighlightedQuote
import app.logdate.shared.model.LocationSummary
import app.logdate.shared.model.MapPoint
import app.logdate.shared.model.MediaGroupItem
import app.logdate.shared.model.PeriodBucket
import app.logdate.shared.model.ReflectionPrompt
import app.logdate.shared.model.Rewind
import app.logdate.shared.model.RewindContent
import app.logdate.shared.model.RewindMetadata
import app.logdate.shared.model.RewindSocialPreset
import app.logdate.shared.model.TopListEntry
import app.logdate.shared.model.TopListEntrySource
import app.logdate.shared.model.TopListKind
import app.logdate.shared.model.Transcript
import app.logdate.shared.model.WeatherContext
import app.logdate.shared.model.WeekStatsSnapshot
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid
import app.logdate.client.database.dao.rewind.RewindContent as StoredRewindContent

internal val rewindContentJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

private const val NARRATIVE_PREFIX = "LD_NARRATIVE:"
private const val TRANSITION_PREFIX = "LD_TRANSITION:"
private const val MAP_PANEL_PREFIX = "LD_MAP_PANEL:"
private const val WEATHER_PANEL_PREFIX = "LD_WEATHER_PANEL:"
private const val PERSONALITY_CARD_PREFIX = "LD_PERSONALITY_CARD:"
private const val TOP_LIST_PREFIX = "LD_TOP_LIST:"
private const val AUDIO_NOTE_PREFIX = "LD_AUDIO_NOTE:"
private const val PERIOD_BREAKDOWN_PREFIX = "LD_PERIOD_BREAKDOWN:"
private const val MEDIA_GROUP_PREFIX = "LD_MEDIA_GROUP:"

// Conversion between Rewind domain content and its stored rows.

/**
 * Converts a RewindTextContentEntity to a domain RewindContent entry.
 *
 * Rich panels are stored as a prefix plus JSON in the text column. A row that has no known prefix,
 * or whose payload no longer decodes, is shown as a plain note so the story never loses the row.
 */
internal fun RewindTextContentEntity.toDomainModel(): RewindContent {
    val prefix = STORED_PREFIXES.firstOrNull { content.startsWith(it) } ?: return plainNote()
    return runCatching { decodeStored(prefix, content.removePrefix(prefix)) }
        .getOrElse {
            Napier.w("Failed to decode $prefix payload for rewind text content", it)
            plainNote()
        }
}

private val STORED_PREFIXES =
    listOf(
        NARRATIVE_PREFIX,
        TRANSITION_PREFIX,
        MAP_PANEL_PREFIX,
        WEATHER_PANEL_PREFIX,
        PERSONALITY_CARD_PREFIX,
        TOP_LIST_PREFIX,
        AUDIO_NOTE_PREFIX,
        PERIOD_BREAKDOWN_PREFIX,
        MEDIA_GROUP_PREFIX,
    )

private fun RewindTextContentEntity.plainNote(): RewindContent =
    RewindContent.TextNote(timestamp = timestamp, sourceId = sourceId, content = content)

private fun RewindTextContentEntity.decodeStored(
    prefix: String,
    json: String,
): RewindContent =
    when (prefix) {
        NARRATIVE_PREFIX -> decodeNarrative(json)
        TRANSITION_PREFIX -> decodeTransition(json)
        MAP_PANEL_PREFIX -> decodeMap(json)
        WEATHER_PANEL_PREFIX -> decodeWeather(json)
        PERSONALITY_CARD_PREFIX -> decodePersonality(json)
        TOP_LIST_PREFIX -> decodeTopList(json)
        AUDIO_NOTE_PREFIX -> decodeAudio(json)
        PERIOD_BREAKDOWN_PREFIX -> decodePeriodBreakdown(json)
        else -> decodeMediaGroup(json)
    }

private fun RewindTextContentEntity.decodeNarrative(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<NarrativeContextPayload>(json)
    return RewindContent.NarrativeContext(
        timestamp = timestamp,
        sourceId = sourceId,
        contextText = payload.contextText,
        backgroundImage = payload.backgroundImage.orEmpty(),
        dateRangeLabel = payload.dateRangeLabel.orEmpty(),
        excerpts = payload.excerpts,
        tally = payload.tally,
    )
}

private fun RewindTextContentEntity.decodeTransition(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<TransitionPayload>(json)
    return RewindContent.Transition(timestamp = timestamp, sourceId = sourceId, transitionText = payload.transitionText)
}

private fun RewindTextContentEntity.decodeMap(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<MapPanelPayload>(json)
    return RewindContent.MapPanel(timestamp = timestamp, sourceId = sourceId, locationPath = payload.locationPath)
}

private fun RewindTextContentEntity.decodeWeather(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<WeatherPanelPayload>(json)
    return RewindContent.WeatherPanel(timestamp = timestamp, sourceId = sourceId, weather = payload.weather)
}

private fun RewindTextContentEntity.decodePersonality(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<PersonalityCardPayload>(json)
    return RewindContent.PersonalityCard(
        timestamp = timestamp,
        sourceId = sourceId,
        stats =
            WeekStatsSnapshot(
                photoCount = payload.photoCount,
                textNoteCount = payload.textNoteCount,
                distinctLocations = payload.distinctLocations,
                distinctPeople = payload.distinctPeople,
                newPlaces = payload.newPlaces,
                audioNoteCount = payload.audioNoteCount,
            ),
        dominantActivity = payload.dominantActivity,
    )
}

private fun RewindTextContentEntity.decodeTopList(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<TopListPayload>(json)
    return RewindContent.TopList(
        timestamp = timestamp,
        sourceId = sourceId,
        kind = payload.kind,
        items =
            payload.items.map { item ->
                val source =
                    item.sourceId
                        ?.let { raw -> runCatching { Uuid.parse(raw) }.getOrNull() }
                        ?.let { TopListEntrySource.Linked(it) }
                        ?: TopListEntrySource.None
                val count = item.count ?: 0
                val subtitle = item.subtitle.orEmpty()
                val detail = item.detail.orEmpty()
                val mediaUri = item.mediaUri.orEmpty()
                when (payload.kind) {
                    TopListKind.PEOPLE -> {
                        TopListEntry.Person(
                            label = item.label,
                            count = count,
                            subtitle = subtitle,
                            detail = detail,
                            source = source,
                            mediaUri = mediaUri,
                        )
                    }

                    TopListKind.PLACES -> {
                        TopListEntry.Place(
                            label = item.label,
                            count = count,
                            subtitle = subtitle,
                            detail = detail,
                            source = source,
                            mediaUri = mediaUri,
                        )
                    }

                    TopListKind.QUOTES -> {
                        TopListEntry.Quote(
                            label = item.label,
                            subtitle = subtitle,
                            detail = detail,
                            source = source,
                        )
                    }
                }
            },
    )
}

private fun RewindTextContentEntity.decodeAudio(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<AudioNotePayload>(json)
    return RewindContent.AudioNote(
        timestamp = timestamp,
        sourceId = sourceId,
        uri = payload.uri,
        durationMs = payload.durationMs,
        transcript = Transcript.fromRaw(payload.transcriptionText),
        caption = payload.caption.orEmpty(),
    )
}

private fun RewindTextContentEntity.decodePeriodBreakdown(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<PeriodBreakdownPayload>(json)
    return RewindContent.PeriodBreakdown(
        timestamp = timestamp,
        sourceId = sourceId,
        heading = payload.heading,
        subtitle = payload.subtitle.orEmpty(),
        buckets = payload.buckets,
    )
}

private fun RewindTextContentEntity.decodeMediaGroup(json: String): RewindContent {
    val payload = rewindContentJson.decodeFromString<MediaGroupPayload>(json)
    return RewindContent.MediaGroup(
        timestamp = timestamp,
        sourceId = sourceId,
        caption = payload.caption.orEmpty(),
        items =
            payload.items.map { item ->
                MediaGroupItem(
                    sourceId = Uuid.parse(item.sourceId),
                    uri = item.uri,
                    dateLabel = item.dateLabel,
                    placeLabel = item.placeLabel.orEmpty(),
                    title = item.title.orEmpty(),
                    quote = item.quote.orEmpty(),
                    originalBody = item.originalBody.orEmpty(),
                )
            },
    )
}

/**
 * Converts a RewindImageContentEntity to a domain Image.
 */
internal fun RewindImageContentEntity.toDomainModel(): RewindContent.Image =
    RewindContent.Image(
        timestamp = timestamp,
        sourceId = sourceId,
        uri = uri,
        caption = caption.orEmpty(),
    )

/**
 * Converts a RewindVideoContentEntity to a domain Video.
 */
internal fun RewindVideoContentEntity.toDomainModel(): RewindContent.Video =
    RewindContent.Video(
        timestamp = timestamp,
        sourceId = sourceId,
        uri = uri,
        caption = caption.orEmpty(),
        duration = Duration.parse(duration),
    )

/**
 * Separates RewindContent items by type and converts to appropriate entities.
 */
internal fun List<RewindContent>.toEntities(
    rewindId: Uuid,
): Triple<
    List<RewindTextContentEntity>,
    List<RewindImageContentEntity>,
    List<RewindVideoContentEntity>,
> {
    val textEntities = mutableListOf<RewindTextContentEntity>()
    val imageEntities = mutableListOf<RewindImageContentEntity>()
    val videoEntities = mutableListOf<RewindVideoContentEntity>()

    forEach { content ->
        when (content) {
            is RewindContent.TextNote -> textEntities.add(content.toTextEntity(rewindId))
            is RewindContent.Image -> imageEntities.add(content.toImageEntity(rewindId))
            is RewindContent.Video -> videoEntities.add(content.toVideoEntity(rewindId))
            is RewindContent.NarrativeContext -> textEntities.add(content.toNarrativeEntity(rewindId))
            is RewindContent.Transition -> textEntities.add(content.toTransitionEntity(rewindId))
            is RewindContent.MapPanel -> textEntities.add(content.toMapPanelEntity(rewindId))
            is RewindContent.WeatherPanel -> textEntities.add(content.toWeatherPanelEntity(rewindId))
            is RewindContent.PersonalityCard -> textEntities.add(content.toPersonalityCardEntity(rewindId))
            is RewindContent.TopList -> textEntities.add(content.toTopListEntity(rewindId))
            is RewindContent.AudioNote -> textEntities.add(content.toAudioNoteEntity(rewindId))
            is RewindContent.PeriodBreakdown -> textEntities.add(content.toPeriodBreakdownEntity(rewindId))
            is RewindContent.MediaGroup -> textEntities.add(content.toMediaGroupEntity(rewindId))
        }
    }

    return Triple(textEntities, imageEntities, videoEntities)
}

/**
 * Converts a TextNote to a RewindTextContentEntity.
 */
internal fun RewindContent.TextNote.toTextEntity(rewindId: Uuid): RewindTextContentEntity =
    RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = content,
    )

internal fun RewindContent.NarrativeContext.toNarrativeEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        NarrativeContextPayload(
            contextText = contextText,
            backgroundImage = backgroundImage.ifBlank { null },
            dateRangeLabel = dateRangeLabel.ifBlank { null },
            excerpts = excerpts,
            tally = tally,
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = NARRATIVE_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.Transition.toTransitionEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload = TransitionPayload(transitionText = transitionText)
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = TRANSITION_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.MapPanel.toMapPanelEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload = MapPanelPayload(locationPath = locationPath)
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = MAP_PANEL_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.WeatherPanel.toWeatherPanelEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload = WeatherPanelPayload(weather = weather)
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = WEATHER_PANEL_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.PersonalityCard.toPersonalityCardEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        PersonalityCardPayload(
            photoCount = stats.photoCount,
            textNoteCount = stats.textNoteCount,
            distinctLocations = stats.distinctLocations,
            distinctPeople = stats.distinctPeople,
            newPlaces = stats.newPlaces,
            dominantActivity = dominantActivity,
            audioNoteCount = stats.audioNoteCount,
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = PERSONALITY_CARD_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.TopList.toTopListEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        TopListPayload(
            kind = kind,
            items =
                items.map { item ->
                    val sourceId = (item.source as? TopListEntrySource.Linked)?.sourceId?.toString()
                    val detail = item.detail.ifBlank { null }
                    when (item) {
                        is TopListEntry.Person -> {
                            SerializableTopListItem(
                                label = item.label,
                                subtitle = item.subtitle.ifBlank { null },
                                count = item.count.takeIf { it > 0 },
                                sourceId = sourceId,
                                detail = detail,
                                mediaUri = item.mediaUri.ifBlank { null },
                            )
                        }

                        is TopListEntry.Place -> {
                            SerializableTopListItem(
                                label = item.label,
                                subtitle = item.subtitle.ifBlank { null },
                                count = item.count.takeIf { it > 0 },
                                sourceId = sourceId,
                                detail = detail,
                                mediaUri = item.mediaUri.ifBlank { null },
                            )
                        }

                        is TopListEntry.Quote -> {
                            SerializableTopListItem(
                                label = item.label,
                                subtitle = item.subtitle.ifBlank { null },
                                count = null,
                                sourceId = sourceId,
                                detail = detail,
                                mediaUri = null,
                            )
                        }
                    }
                },
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = TOP_LIST_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.PeriodBreakdown.toPeriodBreakdownEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        PeriodBreakdownPayload(
            heading = heading,
            subtitle = subtitle.ifBlank { null },
            buckets = buckets,
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = PERIOD_BREAKDOWN_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.MediaGroup.toMediaGroupEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        MediaGroupPayload(
            caption = caption.ifBlank { null },
            items =
                items.map { item ->
                    SerializableMediaGroupItem(
                        sourceId = item.sourceId.toString(),
                        uri = item.uri,
                        dateLabel = item.dateLabel,
                        placeLabel = item.placeLabel.ifBlank { null },
                        title = item.title.ifBlank { null },
                        quote = item.quote.ifBlank { null },
                        originalBody = item.originalBody.ifBlank { null },
                    )
                },
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = MEDIA_GROUP_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

internal fun RewindContent.AudioNote.toAudioNoteEntity(rewindId: Uuid): RewindTextContentEntity {
    val payload =
        AudioNotePayload(
            uri = uri,
            durationMs = durationMs,
            transcriptionText = transcript.textOrEmpty.ifBlank { null },
            caption = caption.ifBlank { null },
        )
    return RewindTextContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        content = AUDIO_NOTE_PREFIX + rewindContentJson.encodeToString(payload),
    )
}

/**
 * Converts an Image to a RewindImageContentEntity.
 */
internal fun RewindContent.Image.toImageEntity(rewindId: Uuid): RewindImageContentEntity =
    RewindImageContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        uri = uri,
        caption = caption.ifBlank { null },
    )

/**
 * Converts a Video to a RewindVideoContentEntity.
 */
internal fun RewindContent.Video.toVideoEntity(rewindId: Uuid): RewindVideoContentEntity =
    RewindVideoContentEntity(
        id = sourceId,
        rewindId = rewindId,
        sourceId = sourceId,
        timestamp = timestamp,
        uri = uri,
        caption = caption.ifBlank { null },
        duration = duration.toString(),
    )
