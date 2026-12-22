package app.logdate.client.domain.media

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.client.repository.media.IndexedMediaRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A photo or video the Library shows but no entry holds, usually a link to a file in the phone's gallery. */
data class DeviceMedia(
    val indexId: Uuid,
    val uri: String,
    val takenAt: Instant,
    val isVideo: Boolean,
)

/** The entry that now holds a [DeviceMedia], and the reference to LogDate's own copy of the file. */
data class SavedMedia(
    val noteId: Uuid,
    val uri: String,
)

/**
 * Saves photos and videos that are only links to the phone's gallery as entries on the day they were
 * taken, so they can go in a journal or a new entry, sync, and outlive the phone's copy.
 *
 * Every file is copied before the first entry is created, so a photo that can't be read leaves
 * nothing behind. A file an entry already holds is not saved twice. The link is dropped at the end:
 * the Library shows LogDate's copy in its place.
 */
class SaveDeviceMediaUseCase(
    private val notesRepository: JournalNotesRepository,
    private val indexedMediaRepository: IndexedMediaRepository,
    private val copyIntoLogDate: suspend (sourceUri: String) -> String,
    private val discardCopy: suspend (managedUri: String) -> Unit,
    private val isLogDateFile: (uri: String) -> Boolean,
) {
    /** Returns one [SavedMedia] for each of [media], in the same order. */
    suspend operator fun invoke(media: List<DeviceMedia>): List<SavedMedia> {
        if (media.isEmpty()) return emptyList()
        val copies = copyAll(media)
        val entries =
            notesRepository.allNotesObserved
                .first()
                .mapNotNull { note -> note.mediaRefOrNull()?.let { ref -> ref to note.uid } }
                .toMap(mutableMapOf())
        val saved =
            media.zip(copies) { item, copy ->
                val noteId = entries[copy] ?: notesRepository.create(item.asNote(copy)).also { entries[copy] = it }
                SavedMedia(noteId, copy)
            }
        media.filterNot { isLogDateFile(it.uri) }.forEach { indexedMediaRepository.remove(it.indexId) }
        return saved
    }

    private suspend fun copyAll(media: List<DeviceMedia>): List<String> {
        val copies = mutableListOf<String>()
        val made = mutableSetOf<String>()
        try {
            media.forEach { item ->
                copies += if (isLogDateFile(item.uri)) item.uri else copyIntoLogDate(item.uri).also(made::add)
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { discardUnused(made) }
            throw failure
        }
        return copies
    }

    /** A copy shares its file with any entry already holding the same photo, so those are kept. */
    private suspend fun discardUnused(copies: Set<String>) {
        if (copies.isEmpty()) return
        runCatching { (copies - notesRepository.notesReferencingMediaPaths(copies)).forEach { discardCopy(it) } }
            .onFailure { error -> Napier.w("Could not remove unused copies of phone photos", error) }
    }

    private fun DeviceMedia.asNote(copy: String): JournalNote =
        if (isVideo) {
            JournalNote.Video(
                uid = Uuid.random(),
                creationTimestamp = takenAt,
                lastUpdated = Clock.System.now(),
                mediaRef = copy,
            )
        } else {
            JournalNote.Image(
                uid = Uuid.random(),
                creationTimestamp = takenAt,
                lastUpdated = Clock.System.now(),
                mediaRef = copy,
            )
        }
}
