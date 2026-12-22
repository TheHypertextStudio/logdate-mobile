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
import app.logdate.shared.model.RewindViewHistory
import app.logdate.shared.model.TopListKind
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

/**
 * A [RewindRepository] that uses a local database as the single source of truth.
 *
 * This implementation handles the storage and retrieval of rewinds, providing
 * a consistent interface for the rest of the application. It uses a Room DAO
 * for persistence and handles the mapping between database entities and domain models.
 */
class OfflineFirstRewindRepository(
    private val cachedRewindDao: CachedRewindDao,
    private val ioDispatcher: CoroutineDispatcher = platformDataDispatcher,
    private val mediaClaimFence: MediaClaimFence = MediaClaimFence.Disabled,
) : RewindRepository {
    private val contentJson = rewindContentJson

    /**
     * Retrieves all rewinds that have been generated.
     *
     * @return Flow emitting a list of all available rewinds
     */
    override fun getAllRewinds(): Flow<List<Rewind>> =
        cachedRewindDao
            .getAllRewinds()
            .map { it.toDomainModels() }

    /**
     * Retrieves a rewind by its unique identifier.
     *
     * @param uid The unique identifier of the rewind to retrieve
     * @return Flow emitting the rewind, or null while no rewind has this id
     */
    override fun getRewind(uid: Uuid): Flow<Rewind?> =
        cachedRewindDao
            .getRewindById(uid)
            .map { rewindEntity -> rewindEntity?.toDomainModel() }

    /**
     * Retrieves a rewind for a given time period.
     *
     * @param start The start of the time period
     * @param end The end of the time period
     * @return Flow emitting the rewind for the given period, or null if none exists
     */
    override fun getRewindBetween(
        start: Instant,
        end: Instant,
    ): Flow<Rewind?> =
        cachedRewindDao
            .getRewindForPeriod(start, end)
            .map { rewindEntity ->
                rewindEntity?.toDomainModel()
            }

    /**
     * Checks if a rewind is available for the given time period.
     *
     * @param start The start of the time period
     * @param end The end of the time period
     * @return True if a rewind exists for the period, false otherwise
     */
    override suspend fun isRewindAvailable(
        start: Instant,
        end: Instant,
    ): Boolean =
        withContext(ioDispatcher) {
            cachedRewindDao.rewindExistsForPeriod(start, end)
        }

    /**
     * Creates a new rewind for the given time period.
     *
     * This method is deprecated and will be removed in a future version.
     * Use the GenerateBasicRewindUseCase instead, which handles the entire
     * rewind generation process.
     *
     * @param start The start of the time period
     * @param end The end of the time period
     * @return The created rewind
     */
    @Deprecated("Use GenerateBasicRewindUseCase instead")
    override suspend fun createRewind(
        start: Instant,
        end: Instant,
    ): Rewind =
        throw UnsupportedOperationException(
            "Direct rewind creation is no longer supported. Use GenerateBasicRewindUseCase instead.",
        )

    /**
     * Saves a rewind to the repository.
     *
     * @param rewind The rewind to save
     */
    override suspend fun saveRewind(rewind: Rewind): Unit =
        withContext(ioDispatcher) {
            mediaClaimFence.withClaim {
                try {
                    val rewindEntity = rewind.toEntity()
                    val (textEntities, imageEntities, videoEntities) = rewind.content.toEntities(rewind.uid)
                    cachedRewindDao.insertRewindWithContent(
                        rewind = rewindEntity,
                        textContent = textEntities,
                        imageContent = imageEntities,
                        videoContent = videoEntities,
                    )

                    Napier.d(
                        "Saved rewind: ${rewind.uid} with ${rewind.content.size} content items " +
                            "(${textEntities.size} text, ${imageEntities.size} images, ${videoEntities.size} videos)",
                    )
                } catch (e: Exception) {
                    Napier.e("Failed to save rewind", e)
                    throw e
                }
            }
        }

    override suspend fun replaceRewind(
        existingUid: Uuid,
        replacement: Rewind,
    ): Unit =
        withContext(ioDispatcher) {
            require(replacement.uid == existingUid)
            mediaClaimFence.withClaim {
                val (textEntities, imageEntities, videoEntities) = replacement.content.toEntities(replacement.uid)
                cachedRewindDao.replaceRewind(
                    existingUid = existingUid,
                    replacement = replacement.toEntity(),
                    textContent = textEntities,
                    imageContent = imageEntities,
                    videoContent = videoEntities,
                )
            }
        }

    override fun getRewindsInRange(
        start: Instant,
        end: Instant,
    ): Flow<List<Rewind>> =
        cachedRewindDao
            .getRewindsContainedIn(start, end)
            .map { it.toDomainModels() }

    override suspend fun markAsViewed(uid: Uuid): Unit =
        withContext(ioDispatcher) {
            val now = Clock.System.now()
            // First view: sets is_viewed=1 and view_count=1. No-ops if already viewed.
            val firstViewApplied = cachedRewindDao.markAsFirstViewed(uid, now)
            // Subsequent views: only bump the count if the first-view path didn't fire.
            if (firstViewApplied == 0) {
                cachedRewindDao.incrementViewCount(uid)
            }
        }

    override suspend fun deleteRewind(uid: Uuid): Unit =
        withContext(ioDispatcher) {
            mediaClaimFence.withClaim { cachedRewindDao.deleteRewind(uid) }
            Napier.d("Deleted rewind: $uid")
        }

    override suspend fun tagAsMilestone(
        uid: Uuid,
        signal: String,
    ): Unit =
        updateMetadata(uid) { current ->
            current.copy(milestones = listOf(signal) + current.milestones, hasDomainMetadata = true)
        }.also { Napier.d("Tagged rewind $uid as milestone: $signal") }

    override suspend fun hideContentFromRewind(
        rewindId: Uuid,
        sourceId: Uuid,
    ) {
        val target = sourceId.toString()
        updateMetadata(rewindId) { current ->
            if (target in current.hiddenSourceIds) current else current.copy(hiddenSourceIds = current.hiddenSourceIds + target)
        }
    }

    override suspend fun unhideContentFromRewind(
        rewindId: Uuid,
        sourceId: Uuid,
    ) {
        val target = sourceId.toString()
        updateMetadata(rewindId) { current ->
            current.copy(hiddenSourceIds = current.hiddenSourceIds.filterNot { it == target })
        }
    }

    override suspend fun saveClosingNote(
        rewindId: Uuid,
        note: String,
    ) {
        val cleaned = note.trim().takeIf { it.isNotEmpty() }
        updateMetadata(rewindId) { current ->
            current.copy(closingNote = cleaned)
        }
    }

    override suspend fun clearClosingNote(rewindId: Uuid) {
        updateMetadata(rewindId) { current ->
            current.copy(closingNote = null)
        }
    }

    private suspend fun updateMetadata(
        uid: Uuid,
        transform: (SerializableRewindMetadata) -> SerializableRewindMetadata,
    ): Unit =
        withContext(ioDispatcher) {
            // Update the existing row in place. REPLACE would delete it first and
            // cascade into panels and replies even though only metadata changed.
            val rewind = cachedRewindDao.getRewindById(uid).firstOrNull() ?: return@withContext
            val metadataObject =
                rewind.metadata?.let { json ->
                    runCatching { contentJson.decodeFromString<SerializableRewindMetadata>(json) }
                        .getOrNull()
                }
                    ?: SerializableRewindMetadata(
                        detectedActivities = emptyList(),
                        locationSummary = null,
                        milestones = emptyList(),
                        peopleHighlighted = emptyList(),
                        hasDomainMetadata = false,
                    )
            val encoded = contentJson.encodeToString(transform(metadataObject))
            cachedRewindDao.updateRewind(rewind.copy(metadata = encoded))
        }

    /**
     * Converts a RewindEntity to a domain Rewind model.
     */
    private suspend fun List<RewindEntity>.toDomainModels(): List<Rewind> {
        val contentByRewind = cachedRewindDao.getContentForRewinds(map { it.uid })
        return map { entity ->
            entity.toDomainModel(contentByRewind[entity.uid] ?: StoredRewindContent(emptyList(), emptyList(), emptyList()))
        }.withDescriptions()
    }

    private suspend fun RewindEntity.toDomainModel(): Rewind =
        listOf(toDomainModel(cachedRewindDao.getContentForRewind(uid))).withDescriptions().single()

    /** Adds the words people wrote for their photos and videos, which stay on the entries themselves. */
    private suspend fun List<Rewind>.withDescriptions(): List<Rewind> {
        val mediaIds = flatMap { rewind -> rewind.content.flatMap { it.describableIds() } }.distinct()
        val words =
            mediaIds
                .chunked(DESCRIPTION_BATCH_SIZE)
                .flatMap { cachedRewindDao.getMediaDescriptions(it) }
                .associate { it.uid to it.altText }
        if (words.isEmpty()) return this
        return map { rewind -> rewind.copy(content = rewind.content.map { it.describedWith(words) }) }
    }

    private fun RewindEntity.toDomainModel(dbContent: StoredRewindContent): Rewind {
        val content = mutableListOf<RewindContent>()

        // Convert text content
        dbContent.textContent.map { it.toDomainModel() }.let { content.addAll(it) }

        // Convert image content
        dbContent.imageContent.map { it.toDomainModel() }.let { content.addAll(it) }

        // Convert video content
        dbContent.videoContent.map { it.toDomainModel() }.let { content.addAll(it) }

        val storedMetadata =
            metadata?.let { json ->
                runCatching { contentJson.decodeFromString<SerializableRewindMetadata>(json) }
                    .getOrNull()
            }
        val orderedContent = restorePanelOrder(content, storedMetadata?.panelOrder.orEmpty())
        val rewindMetadata = storedMetadata?.takeIf { it.hasDomainMetadata }?.toDomainModel() ?: RewindMetadata.EMPTY
        val hiddenIds =
            storedMetadata
                ?.hiddenSourceIds
                ?.mapNotNull { raw -> runCatching { Uuid.parse(raw) }.getOrNull() }
                ?.toSet()
                ?: emptySet()
        val preset = storedMetadata?.socialPreset ?: RewindSocialPreset.STANDARD
        val viewHistory =
            if (isViewed) {
                RewindViewHistory.Viewed(
                    firstViewedAt = firstViewedAt ?: generationDate,
                    viewCount = viewCount.coerceAtLeast(1),
                )
            } else {
                RewindViewHistory.Unviewed
            }

        return Rewind(
            uid = uid,
            startDate = startDate,
            endDate = endDate,
            generationDate = generationDate,
            label = label,
            title = title,
            content = orderedContent,
            metadata = rewindMetadata,
            viewHistory = viewHistory,
            hiddenSourceIds = hiddenIds,
            closingNote = storedMetadata?.closingNote.orEmpty(),
            socialPreset = preset,
        )
    }

    private fun restorePanelOrder(
        content: List<RewindContent>,
        panelOrder: List<String>,
    ): List<RewindContent> {
        if (panelOrder.isEmpty()) return content.sortedBy { it.timestamp }
        val remaining = content.toMutableList()
        val ordered =
            panelOrder.mapNotNull { sourceId ->
                val index = remaining.indexOfFirst { it.sourceId.toString() == sourceId }
                if (index < 0) null else remaining.removeAt(index)
            }
        return ordered + remaining.sortedBy { it.timestamp }
    }

    /**
     * Converts a domain Rewind model to a RewindEntity.
     */
    private fun Rewind.toEntity(): RewindEntity {
        val isViewed: Boolean
        val firstViewedAt: Instant?
        val viewCount: Int
        when (val history = viewHistory) {
            RewindViewHistory.Unviewed -> {
                isViewed = false
                firstViewedAt = null
                viewCount = 0
            }

            is RewindViewHistory.Viewed -> {
                isViewed = true
                firstViewedAt = history.firstViewedAt
                viewCount = history.viewCount
            }
        }
        return RewindEntity(
            uid = uid,
            startDate = startDate,
            endDate = endDate,
            generationDate = generationDate,
            label = label,
            title = title,
            isViewed = isViewed,
            firstViewedAt = firstViewedAt,
            viewCount = viewCount,
            metadata =
                if (
                    metadata.isEmpty &&
                    content.isEmpty() &&
                    hiddenSourceIds.isEmpty() &&
                    closingNote.isBlank() &&
                    socialPreset == RewindSocialPreset.STANDARD
                ) {
                    null
                } else {
                    val stored =
                        if (metadata.isEmpty) {
                            SerializableRewindMetadata(
                                detectedActivities = emptyList(),
                                locationSummary = null,
                                milestones = emptyList(),
                                peopleHighlighted = emptyList(),
                                hasDomainMetadata = false,
                            )
                        } else {
                            SerializableRewindMetadata.fromDomainModel(metadata)
                        }
                    contentJson.encodeToString(
                        stored.copy(
                            panelOrder = content.map { it.sourceId.toString() },
                            hiddenSourceIds = hiddenSourceIds.map { it.toString() },
                            closingNote = closingNote.trim().takeIf { it.isNotEmpty() },
                            socialPreset = socialPreset,
                        ),
                    )
                },
        )
    }
}

/** Two lists of this many ids fit in one SQLite query on every supported phone. */
private const val DESCRIPTION_BATCH_SIZE = 400

private fun RewindContent.describableIds(): List<Uuid> =
    when (this) {
        is RewindContent.Image, is RewindContent.Video -> listOf(sourceId)
        is RewindContent.MediaGroup -> items.map { it.sourceId }
        else -> emptyList()
    }

private fun RewindContent.describedWith(words: Map<Uuid, String>): RewindContent =
    when (this) {
        is RewindContent.Image -> copy(altText = words[sourceId].orEmpty())
        is RewindContent.Video -> copy(altText = words[sourceId].orEmpty())
        is RewindContent.MediaGroup -> copy(items = items.map { it.copy(altText = words[it.sourceId].orEmpty()) })
        else -> this
    }
