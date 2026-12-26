package app.logdate.client.data.media

import app.logdate.client.database.dao.AudioNoteDao
import app.logdate.client.database.dao.ImageNoteDao
import app.logdate.client.database.dao.VideoNoteDao
import app.logdate.client.database.dao.media.IndexedMediaDao
import app.logdate.client.media.storage.LibraryLeftovers
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaReference
import app.logdate.client.media.storage.StoredMediaReferences
import app.logdate.client.media.storage.UnavailableMediaReferences
import app.logdate.client.sync.SyncTransactionManager
import kotlinx.coroutines.flow.first
import kotlin.time.Instant

/**
 * Finds [LibraryLeftovers] by comparing the media index with the entries.
 *
 * LogDate's own media only ever enters the index together with its entry, so an indexed file that
 * no entry holds means the entry was deleted. The one other way to get there is an entry whose file
 * was replaced, for example by a recovered copy. The index then still lists the old file, at the
 * entry's own time, and does not list the new one. Those are not leftovers.
 */
class IndexedMediaLeftovers(
    private val imageNoteDao: ImageNoteDao,
    private val videoNoteDao: VideoNoteDao,
    private val audioNoteDao: AudioNoteDao,
    private val indexedMediaDao: IndexedMediaDao,
    private val mediaReferences: StoredMediaReferences,
    private val transactions: SyncTransactionManager,
) : LibraryLeftovers {
    override suspend fun find(): Set<String> = transactions.withTransaction { leftovers().mapTo(mutableSetOf()) { it.reference } }

    override suspend fun remove(references: Set<String>) {
        if (references.isEmpty()) return
        val stored = references.mapTo(mutableSetOf(), mediaReferences::storedReference)
        transactions.withTransaction {
            leftovers().filter { it.reference in stored }.forEach { leftover ->
                indexedMediaDao.removeImageByUri(leftover.writtenAs)
                indexedMediaDao.removeVideoByUri(leftover.writtenAs)
            }
        }
    }

    private suspend fun leftovers(): List<Media> {
        val listed =
            indexedMediaDao.getAllIndexedImages().first().map { media(it.uri, it.timestamp) } +
                indexedMediaDao.getAllIndexedVideos().first().map { media(it.uri, it.timestamp) }
        val held =
            imageNoteDao.getAll().map { media(it.contentUri, it.created) } +
                videoNoteDao.getAll().map { media(it.contentUri, it.created) } +
                audioNoteDao.getAll().map { media(it.contentUri, it.created) }

        val heldReferences = held.mapTo(mutableSetOf()) { it.reference }
        val listedReferences = listed.mapTo(mutableSetOf()) { it.reference }
        val timesOfUnlistedMedia = held.filter { it.reference !in listedReferences }.mapTo(mutableSetOf()) { it.time }
        return listed.filter { it.isInLibraryFolder() && it.reference !in heldReferences && it.time !in timesOfUnlistedMedia }
    }

    private fun media(
        writtenAs: String,
        time: Instant,
    ) = Media(
        writtenAs = writtenAs,
        // An entry whose file has not come back from a restore still holds that file.
        reference = mediaReferences.storedReference(UnavailableMediaReferences.nativeSource(writtenAs) ?: writtenAs),
        time = time.toEpochMilliseconds(),
    )

    private class Media(
        val writtenAs: String,
        val reference: String,
        val time: Long,
    ) {
        fun isInLibraryFolder(): Boolean =
            (MediaReference.parse(reference) as? MediaReference.Owned)?.ref?.collection == MediaCollection.Library
    }
}
