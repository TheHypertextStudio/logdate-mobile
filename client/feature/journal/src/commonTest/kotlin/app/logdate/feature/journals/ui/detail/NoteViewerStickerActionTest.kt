package app.logdate.feature.journals.ui.detail

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The note viewer offers Make a sticker on photo notes only. */
class NoteViewerStickerActionTest {
    private val at = Instant.parse("2026-03-01T12:00:00Z")
    private val shared = NoteViewerShared(noteId = Uuid.random(), createdAt = at, lastUpdated = at, location = null)
    private var made: Pair<String, Uuid?>? = null
    private val host: (String, Uuid?) -> Unit = { uri, note -> made = uri to note }

    @Test
    fun `a photo note offers Make a sticker for the photo and its note`() {
        assertNotNull(noteViewerStickerAction(NoteViewerUiState.ImageContent(shared, "file:///lake.jpg"), host)).invoke()

        assertEquals("file:///lake.jpg" to shared.noteId, made)
    }

    @Test
    fun `video and text notes offer no sticker`() {
        assertNull(noteViewerStickerAction(NoteViewerUiState.VideoContent(shared, "file:///waves.mp4"), host))
        assertNull(noteViewerStickerAction(NoteViewerUiState.TextContent(shared, "A walk"), host))
        assertNull(noteViewerStickerAction(NoteViewerUiState.Loading, host))
    }

    @Test
    fun `without a host action no note offers a sticker`() {
        assertNull(noteViewerStickerAction(NoteViewerUiState.ImageContent(shared, "file:///lake.jpg"), onMakeSticker = null))
    }
}
