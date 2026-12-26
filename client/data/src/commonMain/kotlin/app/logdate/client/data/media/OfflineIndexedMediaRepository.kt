package app.logdate.client.data.media

import app.logdate.client.database.dao.media.IndexedMediaDao
import app.logdate.client.database.dao.media.MediaExifDao
import app.logdate.client.database.entities.media.IndexedImageEntity
import app.logdate.client.database.entities.media.IndexedVideoEntity
import app.logdate.client.database.entities.media.MediaDimensions
import app.logdate.client.media.storage.MediaClaimFence
import app.logdate.client.repository.media.ExifMetadata
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.media.MediaPixelSize
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Offline-first implementation of [IndexedMediaRepository] that stores data in a local database.
 *
 * This repository allows the application to index and retrieve external media files (images and videos)
 * so they can be included in journals, rewinds, and other features.
 */
class OfflineIndexedMediaRepository(
    private val indexedMediaDao: IndexedMediaDao,
    private val mediaExifDao: MediaExifDao,
    private val mediaClaimFence: MediaClaimFence = MediaClaimFence.Disabled,
) : IndexedMediaRepository {
    override suspend fun indexImage(
        uri: String,
        timestamp: Instant,
    ): IndexedMedia.Image = mediaClaimFence.withClaim { indexImageWhileClaimed(uri, timestamp) }

    private suspend fun indexImageWhileClaimed(
        uri: String,
        timestamp: Instant,
    ): IndexedMedia.Image {
        // Check if already indexed
        if (indexedMediaDao.isImageIndexed(uri)) {
            Napier.d("Image already indexed: $uri")
            val existing = indexedMediaDao.getImageByUri(uri)
            if (existing != null) {
                return mapToIndexedImage(existing)
            }
            // If we got here, something went wrong with the existing image - proceed to reindex
        }

        return try {
            val uid = Uuid.random()

            // For a basic implementation, we'll create an image entity with default values
            // In a real implementation, we'd extract metadata from the actual image file
            val imageEntity =
                IndexedImageEntity(
                    uid = uid,
                    uri = uri,
                    timestamp = timestamp,
                    indexedAt = Clock.System.now(),
                    mimeType = "image/jpeg", // Assumed default
                    fileSize = 0, // Default value
                    dimensions =
                        MediaDimensions(
                            width = 0, // Default value
                            height = 0, // Default value
                        ),
                    location = null,
                )

            indexedMediaDao.insertImage(imageEntity)

            IndexedMedia.Image(
                uid = uid,
                uri = uri,
                timestamp = timestamp,
                caption = null,
            )
        } catch (e: Exception) {
            Napier.e("Failed to index image", e)
            throw IllegalStateException("Failed to index image: ${e.message}", e)
        }
    }

    override suspend fun indexVideo(
        uri: String,
        timestamp: Instant,
        duration: Duration,
    ): IndexedMedia.Video = mediaClaimFence.withClaim { indexVideoWhileClaimed(uri, timestamp, duration) }

    private suspend fun indexVideoWhileClaimed(
        uri: String,
        timestamp: Instant,
        duration: Duration,
    ): IndexedMedia.Video {
        // Check if already indexed
        if (indexedMediaDao.isVideoIndexed(uri)) {
            Napier.d("Video already indexed: $uri")
            val existing = indexedMediaDao.getVideoByUri(uri)
            if (existing != null) {
                return mapToIndexedVideo(existing)
            }
            // If we got here, something went wrong with the existing video - proceed to reindex
        }

        return try {
            val uid = Uuid.random()

            // For a basic implementation, we'll create a video entity with default values
            // In a real implementation, we'd extract metadata from the actual video file
            val videoEntity =
                IndexedVideoEntity(
                    uid = uid,
                    uri = uri,
                    timestamp = timestamp,
                    indexedAt = Clock.System.now(),
                    mimeType = "video/mp4", // Assumed default
                    fileSize = 0, // Default value
                    dimensions =
                        MediaDimensions(
                            width = 0, // Default value
                            height = 0, // Default value
                        ),
                    location = null,
                    duration = duration,
                )

            indexedMediaDao.insertVideo(videoEntity)

            IndexedMedia.Video(
                uid = uid,
                uri = uri,
                timestamp = timestamp,
                caption = null,
                duration = duration,
            )
        } catch (e: Exception) {
            Napier.e("Failed to index video", e)
            throw IllegalStateException("Failed to index video: ${e.message}", e)
        }
    }

    override suspend fun getByUid(uid: Uuid): IndexedMedia? {
        // Try as image first
        val image = indexedMediaDao.getImageById(uid).firstOrNull()
        if (image != null) {
            return mapToIndexedImage(image)
        }

        // Try as video
        val video = indexedMediaDao.getVideoById(uid).firstOrNull()
        if (video != null) {
            return mapToIndexedVideo(video)
        }

        return null
    }

    override fun getForPeriod(
        startTime: Instant,
        endTime: Instant,
    ): Flow<List<IndexedMedia>> =
        combine(
            indexedMediaDao.getImagesForPeriod(startTime, endTime),
            indexedMediaDao.getVideosForPeriod(startTime, endTime),
        ) { images, videos ->
            val result = mutableListOf<IndexedMedia>()
            result.addAll(images.map { mapToIndexedImage(it) })
            result.addAll(videos.map { mapToIndexedVideo(it) })
            result.sortedBy { it.timestamp }
        }

    override suspend fun isIndexed(uri: String): Boolean = indexedMediaDao.isMediaIndexed(uri)

    override suspend fun remove(uid: Uuid): Boolean = mediaClaimFence.withClaim { removeWhileClaimed(uid) }

    private suspend fun removeWhileClaimed(uid: Uuid): Boolean =
        try {
            // Try to remove as both types - only one will succeed
            val imageDeleted = indexedMediaDao.removeImage(uid)
            val videoDeleted = indexedMediaDao.removeVideo(uid)

            // Return true if either operation deleted something
            imageDeleted > 0 || videoDeleted > 0
        } catch (e: Exception) {
            Napier.e("Failed to remove media", e)
            false
        }

    override suspend fun removeByUri(uri: String) =
        mediaClaimFence.withClaim {
            indexedMediaDao.removeImageByUri(uri)
            indexedMediaDao.removeVideoByUri(uri)
        }

    override suspend fun updateCaption(
        uid: Uuid,
        caption: String?,
    ): IndexedMedia? {
        // This will need to be implemented when we add caption support to the new entities
        // For now, return null as captions are not yet supported
        Napier.d("Caption updates not yet supported in the new entity model")
        return null
    }

    override fun observeAllMedia(): Flow<List<IndexedMedia>> =
        combine(
            indexedMediaDao.getAllIndexedImages(),
            indexedMediaDao.getAllIndexedVideos(),
        ) { images, videos ->
            val result = mutableListOf<IndexedMedia>()
            result.addAll(images.map { mapToIndexedImage(it) })
            result.addAll(videos.map { mapToIndexedVideo(it) })
            result.sortedByDescending { it.timestamp }
        }

    override fun getMediaCount(): Flow<Int> =
        combine(
            indexedMediaDao.getAllIndexedImages(),
            indexedMediaDao.getAllIndexedVideos(),
        ) { images, videos ->
            images.size + videos.size
        }

    override suspend fun getExifMetadata(uid: Uuid): ExifMetadata? =
        try {
            mediaExifDao.getByMediaUid(uid)?.let { entity ->
                ExifMetadata(
                    cameraMake = entity.cameraMake,
                    cameraModel = entity.cameraModel,
                    aperture = entity.aperture,
                    iso = entity.iso,
                    focalLength = entity.focalLength,
                    shutterSpeed = entity.shutterSpeed,
                )
            }
        } catch (e: Exception) {
            Napier.e("Failed to load EXIF metadata", e)
            null
        }

    override suspend fun saveSizes(sizes: Map<Uuid, MediaPixelSize>) {
        if (sizes.isEmpty()) return
        indexedMediaDao.setSizes(sizes.mapValues { (_, size) -> MediaDimensions(size.widthPx, size.heightPx) })
    }

    // Helper methods to map database entities to domain models

    private fun mapToIndexedImage(entity: IndexedImageEntity): IndexedMedia.Image =
        IndexedMedia.Image(
            uid = entity.uid,
            uri = entity.uri,
            timestamp = entity.timestamp,
            caption = null, // Caption not yet supported in new entity model
            widthPx = entity.dimensions.width.takeIf { it > 0 },
            heightPx = entity.dimensions.height.takeIf { it > 0 },
            mimeType = entity.mimeType.takeIf { it.isNotBlank() },
        )

    private fun mapToIndexedVideo(entity: IndexedVideoEntity): IndexedMedia.Video =
        IndexedMedia.Video(
            uid = entity.uid,
            uri = entity.uri,
            timestamp = entity.timestamp,
            caption = null, // Caption not yet supported in new entity model
            duration = entity.duration,
            widthPx = entity.dimensions.width.takeIf { it > 0 },
            heightPx = entity.dimensions.height.takeIf { it > 0 },
            mimeType = entity.mimeType.takeIf { it.isNotBlank() },
        )
}
