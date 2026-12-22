package app.logdate.client.data.stickers

import app.logdate.client.database.dao.StickerDao
import app.logdate.client.media.MediaManager
import app.logdate.client.media.storage.MediaClaimFence
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.media.storage.StoredMediaReferences
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * The person's stickers, stored on this device.
 *
 * File references are stored in the spelling [mediaReferences] gives them, as every repository that
 * persists media references does. Writes run inside the [mediaClaimFence] so media reclamation cannot
 * delete the source photo or cut-out image that a new sticker references.
 */
class OfflineFirstStickerRepository(
    private val stickerDao: StickerDao,
    private val mediaManager: MediaManager,
    private val mediaReferences: StoredMediaReferences,
    private val mediaReclamation: MediaReclamationJournal = MediaReclamationJournal.None,
    private val mediaClaimFence: MediaClaimFence = MediaClaimFence.Disabled,
    private val clock: Clock = Clock.System,
) : StickerRepository {
    override fun observeStickers(): Flow<List<Sticker>> =
        stickerDao.observeStickers().map { rows -> rows.mapNotNull { it.toStickerOrNull() } }

    override suspend fun createSticker(sticker: NewSticker): Sticker {
        val now = clock.now()
        val created =
            Sticker(
                id = Uuid.random(),
                kind = sticker.kind,
                artwork = sticker.artwork,
                maskUri = sticker.maskUri,
                source = sticker.source,
                sourceCapturedAt = sticker.sourceCapturedAt,
                sourcePlace = sticker.sourcePlace,
                favorite = false,
                style = sticker.style,
                label = null,
                description = null,
                createdAt = now,
                updatedAt = now,
                syncVersion = 0,
            ).withStoredReferences()
        mediaClaimFence.withClaim { stickerDao.upsert(created.toEntity()) }
        return created
    }

    /**
     * Each file is recorded for reclamation before it is deleted. Android shares files by content and
     * leaves the deletion to its collector, which checks every owner; the other platforms name each
     * written file anew, so a file no sticker uses belongs to the save that failed.
     */
    override suspend fun discardUnsavedFiles(uris: Collection<String>) {
        mediaClaimFence.withClaim {
            val used = stickerDao.mediaReferences().mapTo(mutableSetOf(), mediaReferences::storedReference)
            uris.distinct().filterNot { mediaReferences.storedReference(it) in used }.forEach { uri ->
                mediaReclamation.recordCandidate(uri)
                mediaManager.deleteOwnedMedia(uri)
            }
        }
    }

    /**
     * The row is changed in place rather than rebuilt from the [Sticker] it reads as, so a style a newer
     * app wrote and this version cannot fully read is written back exactly as stored.
     */
    override suspend fun replaceSourceMedia(
        id: Uuid,
        mediaRef: String,
    ): Sticker? =
        mediaClaimFence.withClaim {
            val row = stickerDao.getSticker(id)?.takeIf { it.toStickerOrNull() != null } ?: return@withClaim null
            val updated = row.withSourceMedia(mediaReferences.storedReference(mediaRef)).copy(updatedAt = clock.now())
            stickerDao.upsert(updated)
            updated.toStickerOrNull()
        }

    /** This sticker with every file reference in the spelling LogDate stores. */
    private fun Sticker.withStoredReferences(): Sticker =
        copy(
            artwork = artwork.copy(uri = mediaReferences.storedReference(artwork.uri)),
            maskUri = maskUri?.let(mediaReferences::storedReference),
            source =
                when (val current = source) {
                    is StickerSource.Cutout -> current.copy(mediaRef = mediaReferences.storedReference(current.mediaRef))
                },
        )
}
