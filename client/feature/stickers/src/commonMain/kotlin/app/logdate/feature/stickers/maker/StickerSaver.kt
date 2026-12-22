package app.logdate.feature.stickers.maker

import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaPayload
import app.logdate.client.media.storage.MediaReference
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.feature.stickers.segmentation.CutoutArtwork
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Everything a cut-out sticker is saved from. [mask] is the selection at the photo's resolution. */
data class StickerDraft(
    val cutout: CutoutArtwork,
    val mask: AlphaMask,
    val style: StickerStyle,
    val sourceUri: String,
    val sourceNoteId: Uuid?,
    val engineId: String,
)

/**
 * Saves a cut-out as a sticker: the artwork and its PNG mask go through [MediaManager], then the
 * row through [StickerRepository], with when and where the source note was captured.
 *
 * Both files are named after the artwork's digest, because the server derives a media id from
 * the file name and re-cutting a sticker must not overwrite its old artwork. If a step before the
 * row is saved fails or is cancelled, [StickerRepository.discardUnsavedFiles] removes the files this
 * call wrote that no saved sticker uses: Android stores media by content, so two stickers can share
 * one file. Once the row is saved the sticker is saved.
 *
 * A source photo LogDate stores is read before anything is written, because until the row exists
 * nothing counts the sticker's use of it: deleting the entry the photo belongs to can remove it
 * meanwhile. On Android the media claim fence orders that deletion before or after the insert, so a
 * photo it removed is missing by the time the insert returns and is written again from those bytes. A photo LogDate
 * does not own, such as one in the person's gallery, is never deleted by LogDate and is not read.
 */
class StickerSaver(
    private val mediaManager: MediaManager,
    private val stickerRepository: StickerRepository,
    private val notesRepository: JournalNotesRepository,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** The saved sticker, or null when it could not be saved (logged, and any partial files removed). */
    suspend fun save(draft: StickerDraft): Sticker? {
        val stem = "sticker-${draft.cutout.sha256.ifEmpty { Uuid.random().toString() }}"
        val written = mutableListOf<String>()
        var source: MediaPayload? = null
        val sticker =
            try {
                source = readSource(draft.sourceUri)
                val moment = draft.sourceNoteId?.let { sourceMoment(it) }
                val artworkUri = mediaManager.saveMedia(artworkPayload(stem, draft.cutout)).also(written::add)
                val maskUri = mediaManager.saveMedia(maskPayload(stem, draft.mask)).also(written::add)
                stickerRepository.createSticker(newSticker(draft, artworkUri, maskUri, moment))
            } catch (cancellation: CancellationException) {
                withContext(NonCancellable) { discard(written) }
                throw cancellation
            } catch (error: Exception) {
                Napier.e("Saving a sticker failed", error)
                discard(written)
                return null
            }
        val (artworkUri, maskUri) = written
        restoreRemovedFiles(artworkUri, maskUri, stem, draft)
        return source?.let { restoreRemovedSource(sticker, it) } ?: sticker
    }

    /**
     * The bytes of a source photo LogDate stores, or null for one it does not own, one already gone,
     * or one that cannot be read; none of these stops the save.
     */
    private suspend fun readSource(uri: String): MediaPayload? {
        if (MediaReference.parse(uri) is MediaReference.External) return null
        return try {
            if (mediaManager.exists(uri)) mediaManager.readMedia(uri) else null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.w("Reading the sticker's source photo failed; saving without a copy to restore it from", error)
            null
        }
    }

    /**
     * Writes the source photo again when it was removed before the row existed. A platform that names
     * each written file anew stores the copy at a new reference, so the sticker is pointed at the copy;
     * a copy the sticker cannot use is removed again. Failures are logged and the saved sticker returned.
     */
    private suspend fun restoreRemovedSource(
        sticker: Sticker,
        source: MediaPayload,
    ): Sticker {
        var restored: String? = null
        return try {
            if (mediaManager.exists(sticker.sourceMediaRef)) return sticker
            val copy = mediaManager.saveMedia(source)
            restored = copy
            stickerRepository.replaceSourceMedia(sticker.id, copy) ?: sticker.also { discard(listOf(copy)) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Writing a saved sticker's removed source photo again failed; the sticker is saved", error)
            restored?.let { discard(listOf(it)) }
            sticker
        }
    }

    /**
     * A failure here is logged and the sticker is still returned: its row is saved, and reporting it
     * unsaved would make a retry save it a second time.
     */
    private suspend fun restoreRemovedFiles(
        artworkUri: String,
        maskUri: String,
        stem: String,
        draft: StickerDraft,
    ) {
        try {
            restoreIfRemoved(artworkUri) { artworkPayload(stem, draft.cutout) }
            restoreIfRemoved(maskUri) { maskPayload(stem, draft.mask) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Writing a saved sticker's removed file again failed; the sticker is saved", error)
        }
    }

    /**
     * Media reclamation can remove a content-addressed file that another sticker used until just now,
     * between saving it here and inserting this sticker. The claim fence finishes that removal before the
     * insert, so by now a missing file stays missing; it is written again from the bytes in hand.
     */
    private suspend fun restoreIfRemoved(
        uri: String,
        payload: suspend () -> MediaPayload,
    ) {
        if (!mediaManager.exists(uri)) mediaManager.saveMedia(payload())
    }

    private suspend fun sourceMoment(noteId: Uuid): SourceMoment? =
        try {
            notesRepository.getNoteById(noteId)?.let { note ->
                SourceMoment(
                    capturedAt = note.creationTimestamp,
                    place = note.location?.place?.let { StickerPlace(id = it.id, name = it.name) },
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.w("Looking up the sticker's source note failed; saving without its moment", error)
            null
        }

    private fun artworkPayload(
        stem: String,
        cutout: CutoutArtwork,
    ) = MediaPayload(
        fileName = "$stem.${extensionFor(cutout.mimeType)}",
        mimeType = cutout.mimeType,
        sizeBytes = cutout.bytes.size.toLong(),
        data = cutout.bytes,
    )

    private suspend fun maskPayload(
        stem: String,
        mask: AlphaMask,
    ): MediaPayload {
        val bytes = withContext(computeDispatcher) { MaskPng.encode(mask) }
        return MediaPayload(fileName = "$stem-mask.png", mimeType = MaskPng.MIME_TYPE, sizeBytes = bytes.size.toLong(), data = bytes)
    }

    private fun newSticker(
        draft: StickerDraft,
        artworkUri: String,
        maskUri: String,
        moment: SourceMoment?,
    ) = NewSticker(
        kind = StickerKind.CUTOUT,
        artwork = StickerArtwork(uri = artworkUri, sha256 = draft.cutout.sha256, width = draft.cutout.width, height = draft.cutout.height),
        maskUri = maskUri,
        source = StickerSource.Cutout(mediaRef = draft.sourceUri, noteId = draft.sourceNoteId, engine = draft.engineId),
        sourceCapturedAt = moment?.capturedAt,
        sourcePlace = moment?.place,
        style = draft.style,
    )

    private suspend fun discard(uris: List<String>) {
        if (uris.isEmpty()) return
        try {
            stickerRepository.discardUnsavedFiles(uris)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Removing an unsaved sticker's files failed: $uris", error)
        }
    }

    private data class SourceMoment(
        val capturedAt: Instant,
        val place: StickerPlace?,
    )
}

private val Sticker.sourceMediaRef: String
    get() =
        when (val cutout = source) {
            is StickerSource.Cutout -> cutout.mediaRef
        }

/** File extension for a cut-out's MIME type: iOS cut-outs are PNG, Android's lossless WebP. */
internal fun extensionFor(mimeType: String): String = if (mimeType == MaskPng.MIME_TYPE) "png" else "webp"
