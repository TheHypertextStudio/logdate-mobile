package app.logdate.server.logdate

import java.util.UUID

/**
 * Serves only the media half of [LogDateMediaBlobRepository] from a [LogDateMediaRepository], for tests
 * that seed media metadata without AT Protocol blobs.
 */
class MediaOnlyLogDateMediaBlobRepository(
    private val mediaRepository: LogDateMediaRepository,
) : LogDateMediaBlobRepository {
    override suspend fun cleanupUnreferencedObject(
        userId: UUID,
        path: String,
        identityEpoch: Long,
        deleteObject: (String) -> Boolean,
    ): Boolean = mediaRepository.cleanupUnreferencedObject(userId, path, identityEpoch, deleteObject)

    override fun upsertMedia(
        userId: UUID,
        media: LogDateMedia,
        identityEpoch: Long,
    ): LogDateMedia = mediaRepository.upsertMedia(userId, media, identityEpoch)

    override suspend fun deleteMediaWithObject(
        userId: UUID,
        mediaId: String,
        deletedAt: Long,
        identityEpoch: Long,
        deleteObject: (String) -> Boolean,
    ): Boolean = mediaRepository.deleteMediaWithObject(userId, mediaId, deletedAt, identityEpoch, deleteObject)

    override fun getMedia(
        userId: UUID,
        mediaId: String,
    ): LogDateMedia? = mediaRepository.getMedia(userId, mediaId)

    override fun deleteMedia(
        userId: UUID,
        mediaId: String,
        deletedAt: Long,
        identityEpoch: Long,
    ) {
        mediaRepository.deleteMedia(userId, mediaId, deletedAt, identityEpoch)
    }

    override fun listMedia(userId: UUID): List<LogDateMedia> = mediaRepository.listAllForUser(userId)

    override fun upsertAtprotoBlob(
        userId: UUID,
        blob: LogDateAtprotoBlob,
        identityEpoch: Long,
    ): LogDateAtprotoBlob {
        requireLegacyIdentityEpoch(identityEpoch)
        return blob
    }

    override fun getAtprotoBlob(
        userId: UUID,
        cid: String,
    ): LogDateAtprotoBlob? = null
}

fun LogDateMediaRepository.asLogDateMediaBlobRepository(): LogDateMediaBlobRepository =
    MediaOnlyLogDateMediaBlobRepository(this)
