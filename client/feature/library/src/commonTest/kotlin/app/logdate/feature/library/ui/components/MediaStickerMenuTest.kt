package app.logdate.feature.library.ui.components

import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.library.ui.LibraryMediaItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class MediaStickerMenuTest {
    private val noteId = Uuid.random()
    private val photo =
        LibraryMediaItem(
            uid = Uuid.random(),
            uri = "file:///lake.jpg",
            isVideo = false,
            timestamp = Instant.parse("2026-03-01T12:00:00Z"),
            noteIds = listOf(noteId),
        )

    @Test
    fun `a photo offers Make a sticker for itself and its note`() {
        var made: Pair<String, Uuid?>? = null

        val items = stickerMenuItems(photo, "Make a sticker") { uri, note -> made = uri to note }
        items.single().onClick()

        assertEquals("Make a sticker", items.single().label)
        assertEquals("file:///lake.jpg" to noteId, made)
    }

    @Test
    fun `anything that isn't a photo offers nothing`() {
        assertTrue(stickerMenuItems(photo.copy(isVideo = true), "Make a sticker") { _, _ -> }.isEmpty())
        assertTrue(stickerMenuItems(photo.copy(isAudio = true), "Make a sticker") { _, _ -> }.isEmpty())
        assertTrue(stickerMenuItems(photo.copy(isHandwriting = true), "Make a sticker") { _, _ -> }.isEmpty())
        assertTrue(stickerMenuItems(photo.copy(sticker = fakeSticker(photo.timestamp)), "Make a sticker") { _, _ -> }.isEmpty())
    }

    @Test
    fun `nothing is offered when stickers are off`() {
        assertTrue(stickerMenuItems(photo, "Make a sticker", onMakeSticker = null).isEmpty())
    }
}
