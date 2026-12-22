package app.logdate.client.data.notes.drafts

import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.PendingMediaType
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.PhotoPresentation
import app.logdate.shared.model.SerializableCameraBlock
import app.logdate.shared.model.SerializableImageBlock
import app.logdate.shared.model.SerializableTextBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SyncedEntryDraftConversionTest {
    private val written = Instant.parse("2026-12-20T18:00:00Z")
    private val edited = written + 5.minutes
    private val place = NoteLocation(NoteCoordinates(latitude = 36.1, longitude = -115.1, altitude = 610.0))

    private val text =
        JournalNote.Text(
            uid = Uuid.random(),
            creationTimestamp = written,
            lastUpdated = written,
            content = "Rain on the skylight",
            location = place,
            timeZoneId = "America/Los_Angeles",
        )
    private val photo =
        JournalNote.Image(
            uid = Uuid.random(),
            creationTimestamp = written,
            lastUpdated = written,
            mediaRef = "media/skylight.jpg",
            caption = "Upstairs",
            presentation = PhotoPresentation.Framed,
            altText = "Raindrops on glass",
        )
    private val recording =
        JournalNote.Audio(
            mediaRef = "media/rain.m4a",
            durationMs = 4_000,
            uid = Uuid.random(),
            creationTimestamp = written,
            lastUpdated = written,
            caption = "The storm",
            transcription = "Listen to that",
        )

    private fun draft(vararg notes: JournalNote) =
        EntryDraft(id = Uuid.random(), notes = notes.toList(), createdAt = written, updatedAt = edited)

    @Test
    fun `a draft and its account copy hold the same writing`() {
        val local = draft(text, photo, recording).copy(selectedJournalIds = listOf(Uuid.random()))
        val synced = assertNotNull(local.toSyncedDraft())

        assertEquals(local, local.withSyncedContent(synced))
        assertTrue(synced.hasSameContentAs(assertNotNull(assertNotNull(synced.toEntryDraft()).toSyncedDraft())))
    }

    @Test
    fun `writing from another device keeps what only this device knows`() {
        val pending = PendingMediaRecord(Uuid.random(), PendingMediaType.AUDIO, written)
        val local = draft(text, recording).copy(markId = "mark", pendingMedia = listOf(pending))
        val synced = assertNotNull(local.toSyncedDraft())
        val changed =
            synced.copy(
                blocks = listOf((synced.blocks.first() as SerializableTextBlock).copy(content = "Rain all night"), synced.blocks.last()),
                lastModifiedAt = edited + 1.minutes,
            )

        val merged = assertNotNull(local.withSyncedContent(changed))

        assertEquals(text.copy(content = "Rain all night", lastUpdated = changed.lastModifiedAt), merged.notes.first())
        assertEquals(recording, merged.notes.last())
        assertEquals("mark", merged.markId)
        assertEquals(listOf(pending), merged.pendingMedia)
        assertEquals(changed.lastModifiedAt, merged.updatedAt)
    }

    @Test
    fun `a note removed or moved on another device is removed or moved here`() {
        val local = draft(text, photo, recording)
        val synced = assertNotNull(local.toSyncedDraft())

        val merged = assertNotNull(local.withSyncedContent(synced.copy(blocks = listOf(synced.blocks[2], synced.blocks[0]))))

        assertEquals(listOf(recording, text), merged.notes)
    }

    @Test
    fun `a draft from another device waits for its photo`() {
        val block = SerializableImageBlock(id = Uuid.random(), timestamp = written)
        val synced = EditorDraft(blocks = listOf(block), createdAt = written, lastModifiedAt = edited)

        assertNull(synced.toEntryDraft())
        val arrived = synced.copy(blocks = listOf(block.copy(uri = "media/arrived.jpg")))
        assertEquals("media/arrived.jpg", assertIs<JournalNote.Image>(assertNotNull(arrived.toEntryDraft()).notes.single()).mediaRef)
    }

    @Test
    fun `a photo already here stays when the account copy has no file for it`() {
        val local = draft(photo)
        val synced = assertNotNull(local.toSyncedDraft())
        val withoutFile = synced.copy(blocks = listOf((synced.blocks.single() as SerializableImageBlock).copy(uri = null)))

        assertEquals(
            photo.mediaRef,
            assertIs<JournalNote.Image>(assertNotNull(local.withSyncedContent(withoutFile)).notes.single()).mediaRef,
        )
    }

    @Test
    fun `a camera capture opens as a photo or a video`() {
        fun captured(uri: String) =
            EditorDraft(
                blocks = listOf(SerializableCameraBlock(Uuid.random(), written, uri = uri)),
                createdAt = written,
                lastModifiedAt = edited,
            ).toEntryDraft()
                ?.notes
                ?.single()

        assertIs<JournalNote.Image>(captured("media/one.jpg"))
        assertIs<JournalNote.Video>(captured("media/two.MP4"))
    }

    @Test
    fun `an unfinished recording and unreadable handwriting stay on this device`() {
        val recordingOnly = draft().copy(pendingMedia = listOf(PendingMediaRecord(Uuid.random(), PendingMediaType.AUDIO, written)))
        val unreadable =
            JournalNote.Handwriting(
                creationTimestamp = written,
                lastUpdated = written,
                document = HandwritingDocument(),
                unreadableContent = "{\"version\":2}",
            )

        assertNull(recordingOnly.toSyncedDraft())
        assertNull(draft(text, unreadable).toSyncedDraft())
    }
}
