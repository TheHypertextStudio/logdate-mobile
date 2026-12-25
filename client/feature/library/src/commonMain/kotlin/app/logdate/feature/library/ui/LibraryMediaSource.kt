package app.logdate.feature.library.ui

import app.logdate.client.repository.journals.HandwritingEntry
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerSource
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A single media item visible in the Library UI.
 *
 * Items may come directly from indexed media or be synthesized from note-backed media until
 * indexing catches up. Matching notes are retained so detail screens can still surface journal
 * and location metadata for whatever the user can currently see in Library.
 */
internal data class LibraryMediaSource(
    val id: Uuid,
    val uri: String,
    val timestamp: Instant,
    val isVideo: Boolean,
    val isAudio: Boolean,
    val durationMs: Long,
    val indexedMedia: IndexedMedia?,
    val matchingNotes: List<JournalNote>,
    /** The handwritten page this is, or null for anything kept in a file. */
    val handwriting: HandwritingEntry? = null,
    /** The postcard or carousel this is, or null for anything else. */
    val canvas: CanvasCover? = null,
    /** The sticker this is, or null for anything else. */
    val sticker: Sticker? = null,
    /** Where the photo that a [sticker] or [canvas] was made from was taken, when that is known. */
    private val photoLocation: NoteLocation? = null,
) {
    val isHandwriting: Boolean get() = handwriting != null

    val isCanvas: Boolean get() = canvas != null

    val isSticker: Boolean get() = sticker != null

    val kind: LibraryKind
        get() =
            when {
                isSticker -> LibraryKind.Sticker
                isCanvas -> LibraryKind.Canvas
                isHandwriting -> LibraryKind.Handwriting
                isAudio -> LibraryKind.Recording
                isVideo -> LibraryKind.Video
                else -> LibraryKind.Photo
            }

    /** The entries that hold it, newest first. Empty when it is only a link to the phone's gallery. */
    val noteIds: List<Uuid> get() = handwriting?.let { listOf(it.noteId) } ?: matchingNotes.map { it.uid }

    /** Where it was made, when one of its entries knows. */
    val location: NoteLocation?
        get() =
            (matchingNotes.map { it.location } + handwriting?.location + photoLocation).firstOrNull { it?.hasLocation == true }

    /** The first caption the person wrote for this media, or an empty string. */
    fun caption(): String =
        matchingNotes
            .map { note ->
                when (note) {
                    is JournalNote.Image -> note.caption
                    is JournalNote.Video -> note.caption
                    else -> ""
                }
            }.plus(listOf(indexedMedia?.caption.orEmpty(), sticker?.label.orEmpty()))
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

    /** What the person said this photo or video shows, or an empty string. */
    fun altText(): String =
        matchingNotes
            .firstNotNullOfOrNull { note ->
                when (note) {
                    is JournalNote.Image -> note.altText
                    is JournalNote.Video -> note.altText
                    else -> ""
                }.ifBlank { null }
            } ?: sticker?.description.orEmpty()
}

/**
 * Builds the user-visible Library dataset from indexed media, notes that hold media, handwriting,
 * postcards and carousels, and stickers.
 *
 * Duplicates are collapsed by URI, and indexed records win when both sources describe the same
 * media. Note-only items remain visible so the Library does not regress while older data is still
 * being reconciled into the indexed media store.
 */
internal fun buildLibraryMediaSources(
    indexedMedia: List<IndexedMedia>,
    notes: List<JournalNote>,
    handwriting: List<HandwritingEntry> = emptyList(),
    canvases: List<CanvasCover> = emptyList(),
    stickers: List<Sticker> = emptyList(),
): List<LibraryMediaSource> {
    val noteMediaByUri =
        notes
            .mapNotNull { note -> note.asLibraryNoteMedia() }
            .groupBy { it.uri }
            .mapValues { (_, noteMedia) -> noteMedia.sortedByDescending { it.note.creationTimestamp } }

    val indexedSources =
        indexedMedia
            .sortedByDescending { it.timestamp }
            .groupBy { it.uri }
            .values
            .map { mediaForUri ->
                val primary = mediaForUri.first()
                LibraryMediaSource(
                    id = primary.uid,
                    uri = primary.uri,
                    timestamp = primary.timestamp,
                    isVideo = primary is IndexedMedia.Video,
                    isAudio = false,
                    durationMs = (primary as? IndexedMedia.Video)?.duration?.inWholeMilliseconds ?: 0L,
                    indexedMedia = primary,
                    matchingNotes = noteMediaByUri[primary.uri]?.map { it.note }.orEmpty(),
                )
            }

    val indexedUris = indexedSources.mapTo(HashSet()) { it.uri }
    val noteOnlySources =
        noteMediaByUri
            .filterKeys { uri -> uri !in indexedUris }
            .values
            .map { noteMedia ->
                val primary = noteMedia.first()
                LibraryMediaSource(
                    id = primary.note.uid,
                    uri = primary.uri,
                    timestamp = primary.note.creationTimestamp,
                    isVideo = primary.isVideo,
                    isAudio = primary.isAudio,
                    durationMs = primary.durationMs,
                    indexedMedia = null,
                    matchingNotes = noteMedia.map { it.note },
                )
            }

    val files = indexedSources + noteOnlySources
    val made = canvasSources(canvases, files) + stickerSources(stickers, files)
    return (files + handwriting.map { it.asLibrarySource() } + made).sortedByDescending { it.timestamp }
}

/**
 * The Library's visible media with constant-time lookup by media id or by the id of a note that
 * shows it, so moving between items never rebuilds or rescans the whole Library.
 */
internal class LibraryMediaIndex(
    val sources: List<LibraryMediaSource>,
) {
    private val positionById: Map<Uuid, Int> =
        buildMap {
            sources.forEachIndexed { position, source ->
                source.noteIds.forEach { noteId -> getOrPut(noteId) { position } }
            }
            sources.forEachIndexed { position, source -> put(source.id, position) }
        }

    fun positionOf(id: Uuid): Int? = positionById[id]

    private val positionByUri: Map<String, Int> by lazy {
        buildMap { sources.forEachIndexed { position, source -> if (source.uri.isNotEmpty()) getOrPut(source.uri) { position } } }
    }

    fun find(id: Uuid): LibraryMediaSource? = positionOf(id)?.let(sources::get)

    /** The photo or video that [sticker] was cut from, or null when it is no longer here. */
    fun photoOf(sticker: Sticker): LibraryMediaSource? =
        when (val source = sticker.source) {
            is StickerSource.Cutout -> positionByUri[source.mediaRef]?.let(sources::get) ?: source.noteId?.let(::find)
        }
}

private data class LibraryNoteMedia(
    val note: JournalNote,
    val uri: String,
    val isVideo: Boolean,
    val isAudio: Boolean = false,
    val durationMs: Long = 0L,
)

/** The sources for [canvases], each at the place of the first of its photos among [files] that has one. */
private fun canvasSources(
    canvases: List<CanvasCover>,
    files: List<LibraryMediaSource>,
): List<LibraryMediaSource> {
    if (canvases.isEmpty()) return emptyList()
    val photos = LibraryMediaIndex(files)
    return canvases.map { canvas ->
        LibraryMediaSource(
            id = canvas.id,
            uri = "",
            timestamp = canvas.createdAt,
            isVideo = false,
            isAudio = false,
            durationMs = 0L,
            indexedMedia = null,
            matchingNotes = emptyList(),
            canvas = canvas,
            photoLocation = canvas.photoRefs.firstNotNullOfOrNull { photos.find(it)?.location },
        )
    }
}

/** The sources for [stickers], each on the day it was made and at the place of the photo it was cut from. */
private fun stickerSources(
    stickers: List<Sticker>,
    files: List<LibraryMediaSource>,
): List<LibraryMediaSource> {
    if (stickers.isEmpty()) return emptyList()
    val photos = LibraryMediaIndex(files)
    return stickers.map { sticker ->
        LibraryMediaSource(
            id = sticker.id,
            uri = "",
            timestamp = sticker.createdAt,
            isVideo = false,
            isAudio = false,
            durationMs = 0L,
            indexedMedia = null,
            matchingNotes = emptyList(),
            sticker = sticker,
            photoLocation = photos.photoOf(sticker)?.location ?: sticker.sourceLocation(),
        )
    }
}

/** Where the sticker itself says its photo was taken, for when that photo is gone. */
private fun Sticker.sourceLocation(): NoteLocation? =
    sourcePlace?.let { place -> place.id?.let { NoteLocation(place = NotePlace(it, place.name)) } }

private fun HandwritingEntry.asLibrarySource() =
    LibraryMediaSource(
        id = noteId,
        uri = "",
        timestamp = createdAt,
        isVideo = false,
        isAudio = false,
        durationMs = 0L,
        indexedMedia = null,
        matchingNotes = emptyList(),
        handwriting = this,
    )

private fun JournalNote.asLibraryNoteMedia(): LibraryNoteMedia? =
    when (this) {
        is JournalNote.Image -> {
            LibraryNoteMedia(note = this, uri = mediaRef, isVideo = false)
        }

        is JournalNote.Video -> {
            LibraryNoteMedia(note = this, uri = mediaRef, isVideo = true)
        }

        is JournalNote.Audio -> {
            LibraryNoteMedia(
                note = this,
                uri = mediaRef,
                isVideo = false,
                isAudio = true,
                durationMs = durationMs,
            )
        }

        else -> {
            null
        }
    }
