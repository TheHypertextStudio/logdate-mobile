package app.logdate.client.domain.media

import app.logdate.client.media.MediaDetails
import app.logdate.client.media.MediaDetailsReader
import app.logdate.client.media.MediaKind
import app.logdate.client.media.phoneGalleryId
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A file that was just added.
 *
 * @property noteId the entry that holds it.
 * @property uri LogDate's own copy.
 * @property replacedLink the Library's link to the phone's copy, which this took the place of.
 */
data class AddedMedia(
    val noteId: Uuid,
    val uri: String,
    val kind: MediaKind,
    val takenAt: Instant,
    val replacedLink: IndexedMedia? = null,
)

/**
 * What came of adding some files.
 *
 * @property existing the entries that already held a file that was given again.
 * @property unsupported how many files were not a photo, video or recording LogDate can keep.
 * @property unreadable how many files could not be read or saved.
 */
data class AddMediaResult(
    val added: List<AddedMedia> = emptyList(),
    val existing: List<Uuid> = emptyList(),
    val unsupported: Int = 0,
    val unreadable: Int = 0,
) {
    operator fun plus(other: AddMediaResult) =
        AddMediaResult(
            added = added + other.added,
            existing = existing + other.existing,
            unsupported = unsupported + other.unsupported,
            unreadable = unreadable + other.unreadable,
        )
}

/**
 * Adds photos, videos and recordings from outside LogDate, each as an entry at the time it was
 * taken, or now when the file does not say.
 *
 * Every file stands alone: one that can't be added never stops the others. A file an entry already
 * holds is not added twice.
 */
class AddMediaUseCase(
    private val notesRepository: JournalNotesRepository,
    private val indexedMediaRepository: IndexedMediaRepository,
    private val detailsReader: MediaDetailsReader,
    private val copyIntoLogDate: suspend (sourceUri: String) -> String,
    private val discardCopy: suspend (managedUri: String) -> Unit,
    private val now: () -> Instant = Clock.System::now,
) {
    /** Adds [uris] in order. [onProgress] is called with how many are finished after each one. */
    suspend operator fun invoke(
        uris: List<String>,
        onProgress: (Int) -> Unit = {},
    ): AddMediaResult {
        if (uris.isEmpty()) return AddMediaResult()
        val entries =
            notesRepository.mediaNotesObserved
                .first()
                .mapNotNull { note -> note.mediaRefOrNull()?.let { ref -> ref to note.uid } }
                .toMap()
        val links = phoneLinks()
        var result = AddMediaResult()
        uris.forEachIndexed { index, uri ->
            try {
                result = result.with(uri, entries, links)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unsupported: IllegalArgumentException) {
                Napier.w("A file is not a type LogDate can keep", unsupported)
                result = result.copy(unsupported = result.unsupported + 1)
            } catch (failure: Exception) {
                Napier.w("Couldn't add a file", failure)
                result = result.copy(unreadable = result.unreadable + 1)
            }
            onProgress(index + 1)
        }
        return result
    }

    /** Takes [added] out again and puts back the links they replaced. */
    suspend fun undo(added: List<AddedMedia>) {
        added.forEach { item ->
            notesRepository.removeById(item.noteId)
            item.replacedLink?.let { restore(it) }
        }
        discardUnused(added.mapTo(mutableSetOf()) { it.uri })
    }

    private suspend fun AddMediaResult.with(
        uri: String,
        entries: Map<String, Uuid>,
        links: Map<Long, IndexedMedia>,
    ): AddMediaResult {
        val details = detailsReader.read(uri) ?: return copy(unsupported = unsupported + 1)
        val copy = copyIntoLogDate(uri)
        entries[copy]?.let { return copy(existing = (existing + it).distinct()) }
        // The same file twice in one go is one photo.
        if (added.any { it.uri == copy }) return this
        val takenAt = details.takenAt ?: now()
        val link = phoneGalleryId(uri)?.let(links::get)
        val noteId =
            try {
                notesRepository.create(details.asNote(copy, takenAt, link?.caption.orEmpty()))
            } catch (failure: Throwable) {
                withContext(NonCancellable) { discardUnused(setOf(copy)) }
                throw failure
            }
        link?.let { indexedMediaRepository.remove(it.uid) }
        return copy(added = added + AddedMedia(noteId, copy, details.kind, takenAt, link))
    }

    /** The Library's links to photos and videos in the phone's gallery, by the gallery's number for them. */
    private suspend fun phoneLinks(): Map<Long, IndexedMedia> =
        indexedMediaRepository
            .observeAllMedia()
            .first()
            .mapNotNull { media -> phoneGalleryId(media.uri)?.let { it to media } }
            .toMap()

    private suspend fun restore(link: IndexedMedia) {
        val restored =
            when (link) {
                is IndexedMedia.Image -> indexedMediaRepository.indexImage(link.uri, link.timestamp)
                is IndexedMedia.Video -> indexedMediaRepository.indexVideo(link.uri, link.timestamp, link.duration)
            }
        link.caption?.let { indexedMediaRepository.updateCaption(restored.uid, it) }
    }

    private suspend fun discardUnused(copies: Set<String>) {
        runCatching { (copies - notesRepository.notesReferencingMediaPaths(copies)).forEach { discardCopy(it) } }
            .onFailure { error -> Napier.w("Couldn't remove unused copies of added files", error) }
    }

    private fun MediaDetails.asNote(
        copy: String,
        takenAt: Instant,
        caption: String,
    ): JournalNote =
        when (kind) {
            MediaKind.Photo -> {
                JournalNote.Image(creationTimestamp = takenAt, lastUpdated = now(), mediaRef = copy, caption = caption)
            }

            MediaKind.Video -> {
                JournalNote.Video(creationTimestamp = takenAt, lastUpdated = now(), mediaRef = copy, caption = caption)
            }

            MediaKind.Recording -> {
                JournalNote.Audio(
                    creationTimestamp = takenAt,
                    lastUpdated = now(),
                    mediaRef = copy,
                    durationMs = duration.inWholeMilliseconds,
                )
            }
        }
}
