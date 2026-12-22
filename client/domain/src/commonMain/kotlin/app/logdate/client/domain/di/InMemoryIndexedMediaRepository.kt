package app.logdate.client.domain.di

import app.logdate.client.repository.media.ExifMetadata
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * In-memory [IndexedMediaRepository] for local-only targets and tests.
 *
 * It indexes transient media objects and returns empty query results when no index is configured.
 */
class InMemoryIndexedMediaRepository : IndexedMediaRepository {
    override suspend fun indexImage(
        uri: String,
        timestamp: Instant,
    ): IndexedMedia.Image =
        IndexedMedia.Image(
            uid = Uuid.random(),
            uri = uri,
            timestamp = timestamp,
            caption = null,
        )

    override suspend fun indexVideo(
        uri: String,
        timestamp: Instant,
        duration: Duration,
    ): IndexedMedia.Video =
        IndexedMedia.Video(
            uid = Uuid.random(),
            uri = uri,
            timestamp = timestamp,
            caption = null,
            duration = duration,
        )

    override suspend fun getByUid(uid: Uuid): IndexedMedia? = null

    override fun getForPeriod(
        startTime: Instant,
        endTime: Instant,
    ): Flow<List<IndexedMedia>> = flowOf(emptyList())

    override suspend fun isIndexed(uri: String): Boolean = false

    override suspend fun updateCaption(
        uid: Uuid,
        caption: String?,
    ): IndexedMedia? = null

    override suspend fun remove(uid: Uuid): Boolean = false

    override fun observeAllMedia(): Flow<List<IndexedMedia>> = flowOf(emptyList())

    override fun getMediaCount(): Flow<Int> = flowOf(0)

    override suspend fun getExifMetadata(uid: Uuid): ExifMetadata? = null

    override suspend fun saveSizes(sizes: Map<Uuid, MediaPixelSize>) = Unit
}
