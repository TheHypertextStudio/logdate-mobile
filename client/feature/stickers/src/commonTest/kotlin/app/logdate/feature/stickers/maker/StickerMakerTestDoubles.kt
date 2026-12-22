package app.logdate.feature.stickers.maker

import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaPayload
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.feature.stickers.segmentation.CutoutArtwork
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal val TEST_NOW: Instant = Instant.parse("2026-10-09T12:00:00Z")

/**
 * A cut-out with a fixed digest, so tests can name the files it becomes. Its bytes are a real PNG
 * of [mask], so code that decodes the artwork can.
 */
internal fun fixedCutout(
    mask: AlphaMask,
    sha256: String = "cut-sha",
    mimeType: String = "image/webp",
): CutoutArtwork =
    CutoutArtwork(
        bytes = MaskPng.encode(mask),
        mimeType = mimeType,
        width = mask.width,
        height = mask.height,
        mask = mask,
        sha256 = sha256,
    )

/** A [width] × [height] mask whose pixels in `[left, right) × [top, bottom)` are fully selected. */
internal fun filledMask(
    width: Int,
    height: Int,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
): AlphaMask =
    AlphaMask(
        width,
        height,
        ByteArray(width * height) { index ->
            val x = index % width
            val y = index / width
            (if (x in left until right && y in top until bottom) 255 else 0).toByte()
        },
    )

/**
 * Records every write. [discardUnsavedFiles] records each request and, given [media], removes each file
 * that is not in [filesInUse], as the real repository keeps files another sticker uses.
 */
class FakeStickerRepository(
    private val media: MediaManager? = null,
) : StickerRepository {
    val stickers = MutableStateFlow<List<Sticker>>(emptyList())
    val created = mutableListOf<NewSticker>()
    val discardRequests = mutableListOf<List<String>>()
    val filesInUse = mutableSetOf<String>()
    var failNextCreate = false

    override fun observeStickers(): Flow<List<Sticker>> = stickers

    override suspend fun createSticker(sticker: NewSticker): Sticker {
        if (failNextCreate) {
            failNextCreate = false
            error("database is locked")
        }
        created += sticker
        val saved =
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
                createdAt = TEST_NOW,
                updatedAt = TEST_NOW,
                syncVersion = 0,
            )
        stickers.value = stickers.value + saved
        return saved
    }

    override suspend fun discardUnsavedFiles(uris: Collection<String>) {
        discardRequests += uris.toList()
        val manager = media ?: return
        uris.distinct().filterNot(filesInUse::contains).forEach { manager.deleteOwnedMedia(it) }
    }

    override suspend fun replaceSourceMedia(
        id: Uuid,
        mediaRef: String,
    ): Sticker? {
        val current = stickers.value.firstOrNull { it.id == id } ?: return null
        val next =
            when (val source = current.source) {
                is StickerSource.Cutout -> current.copy(source = source.copy(mediaRef = mediaRef))
            }
        stickers.value = stickers.value.map { if (it.id == id) next else it }
        return next
    }
}

/** Records every payload and can fail a chosen save; files land at `file:///tmp/<name>`. */
class RecordingMediaManager : InMemoryMediaManager() {
    val savedPayloads = mutableListOf<MediaPayload>()
    var failOnSaveNumber: Int? = null

    override suspend fun saveMedia(payload: MediaPayload): String {
        if (failOnSaveNumber == savedPayloads.size + 1) error("disk full")
        savedPayloads += payload
        return super.saveMedia(payload)
    }
}

class FakeNotesRepository(
    notes: List<JournalNote> = emptyList(),
) : JournalNotesRepository {
    private val notesFlow = MutableStateFlow(notes)
    var failLookups = false

    override val allNotesObserved: Flow<List<JournalNote>> = notesFlow

    override fun observeNotesInJournal(journalId: Uuid): Flow<List<JournalNote>> = notesFlow

    override suspend fun getAllJournalNoteLinks(): List<Pair<Uuid, Uuid>> = emptyList()

    override fun observeNotesInRange(
        start: Instant,
        end: Instant,
    ): Flow<List<JournalNote>> = notesFlow

    override fun observeNotesPage(
        pageSize: Int,
        offset: Int,
    ): Flow<List<JournalNote>> = notesFlow

    override fun observeNotesStream(pageSize: Int): Flow<List<JournalNote>> = notesFlow

    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> = notesFlow

    override suspend fun getNoteById(noteId: Uuid): JournalNote? {
        if (failLookups) error("notes unavailable")
        return notesFlow.value.firstOrNull { it.uid == noteId }
    }

    override suspend fun create(note: JournalNote): Uuid {
        notesFlow.value = notesFlow.value + note
        return note.uid
    }

    override suspend fun remove(note: JournalNote) {
        notesFlow.value = notesFlow.value.filterNot { it.uid == note.uid }
    }

    override suspend fun removeById(noteId: Uuid) {
        notesFlow.value = notesFlow.value.filterNot { it.uid == noteId }
    }

    override suspend fun create(
        note: JournalNote,
        journalId: Uuid,
    ) {
        notesFlow.value = notesFlow.value + note
    }

    override suspend fun removeFromJournal(
        noteId: Uuid,
        journalId: Uuid,
    ) = Unit
}
