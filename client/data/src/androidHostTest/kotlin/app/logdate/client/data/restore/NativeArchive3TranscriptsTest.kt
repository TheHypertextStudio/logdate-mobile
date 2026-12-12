package app.logdate.client.data.restore

import app.logdate.client.database.entities.TranscriptionEntity
import app.logdate.client.database.entities.TranscriptionStatus
import app.logdate.client.domain.restore.archive3.NativeArchive3TranscriptionWork
import app.logdate.client.domain.restore.archive3.NativeArchive3TranscriptionWork.Phase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import app.logdate.client.repository.transcription.TranscriptSegment
import app.logdate.client.repository.transcription.TranscriptSource
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class NativeArchive3TranscriptsTest {
    private val timestamp = Instant.parse("2026-12-04T00:00:00Z")
    private val json = Json { encodeDefaults = true }

    @Test
    fun `a final transcript of the current recording travels on its note without work`() {
        val note = recording()
        val carried =
            carry(
                note,
                row(note, TranscriptionStatus.COMPLETED, document(TranscriptDocumentStatus.FINAL, revision = 3)),
            )
        assertEquals(document(TranscriptDocumentStatus.FINAL, revision = 3), audio(carried).transcript)
        assertTrue(carried.work.isEmpty())
        assertTrue(carried.unsupported.isEmpty())
    }

    @Test
    fun `a legacy plain-text transcript travels as a final transcript`() {
        val note = recording()
        val carried = carry(note, row(note, TranscriptionStatus.COMPLETED, null, text = "Old words"))
        assertEquals("Old words", audio(carried).transcript?.plainText)
        assertEquals(TranscriptDocumentStatus.FINAL, audio(carried).transcript?.status)
        assertTrue(carried.work.isEmpty())
    }

    @Test
    fun `unfinished work keeps its phase, partial transcript and base revision`() {
        val note = recording()
        val cases =
            listOf(
                Triple(TranscriptionStatus.PENDING, null, work(note, Phase.QUEUED, null, 0)),
                Triple(TranscriptionStatus.IN_PROGRESS, null, work(note, Phase.RUNNING, null, 0)),
                Triple(TranscriptionStatus.FAILED, null, work(note, Phase.RETRY, null, 1)),
                Triple(
                    TranscriptionStatus.IN_PROGRESS,
                    document(TranscriptDocumentStatus.REFINING, 4),
                    work(note, Phase.REFINING, 4, 0),
                ),
                Triple(
                    TranscriptionStatus.PENDING,
                    document(TranscriptDocumentStatus.LISTENING, 2),
                    work(note, Phase.REFINING, 2, 0),
                ),
                Triple(
                    TranscriptionStatus.FAILED,
                    document(TranscriptDocumentStatus.REFINING, 5),
                    work(note, Phase.RETRY, 5, 1),
                ),
            )
        for ((status, document, expected) in cases) {
            val carried = carry(note, row(note, status, document))
            assertEquals(listOf(expected), carried.work, "$status $document")
            assertEquals(document, audio(carried).transcript)
            assertTrue(carried.unsupported.isEmpty())
        }
    }

    @Test
    fun `a final transcript carries no job even while Android still had work queued for it`() {
        val note = recording()
        for (status in listOf(TranscriptionStatus.PENDING, TranscriptionStatus.IN_PROGRESS, TranscriptionStatus.FAILED)) {
            val carried = carry(note, row(note, status, document(TranscriptDocumentStatus.FINAL, revision = 1)))
            assertEquals(TranscriptDocumentStatus.FINAL, audio(carried).transcript?.status)
            assertTrue(carried.work.isEmpty(), status.name)
        }
    }

    @Test
    fun `a transcript of an earlier recording stays behind and its job starts over`() {
        val note = recording()
        val final = document(TranscriptDocumentStatus.FINAL, revision = 2)
        val replaced =
            carry(note, row(note, TranscriptionStatus.COMPLETED, final).copy(mediaUri = "file:///private/older.m4a"))
        assertNull(audio(replaced).transcript)
        assertEquals(listOf(work(note, Phase.COMPLETED, null, 0)), replaced.work)
        val trimmed = carry(note, row(note, TranscriptionStatus.IN_PROGRESS, final).copy(mediaDurationMs = 1_000))
        assertNull(audio(trimmed).transcript)
        assertEquals(listOf(work(note, Phase.RUNNING, null, 0)), trimmed.work)
    }

    @Test
    fun `a recording that was never queued gains no job`() {
        val note = recording()
        val carried = NativeArchive3Transcripts.carry(listOf(note), emptyList())
        assertEquals(listOf<JournalNote>(note), carried.notes)
        assertTrue(carried.work.isEmpty())
    }

    @Test
    fun `transcripts the receiver cannot keep refuse the transfer`() {
        val note = recording()
        val unreadable = row(note, TranscriptionStatus.COMPLETED, null).copy(documentJson = "{not json")
        assertEquals(setOf("transcriptUnreadable"), carry(note, unreadable).unsupported)
        val repeated =
            document(TranscriptDocumentStatus.FINAL, 1).let { it.copy(segments = it.segments + it.segments) }
        assertEquals(
            setOf("transcriptInvalid"),
            carry(note, row(note, TranscriptionStatus.COMPLETED, repeated)).unsupported,
        )
        val orphan = row(note, TranscriptionStatus.PENDING, null).copy(noteId = Uuid.random())
        assertEquals(setOf("transcriptionWithoutRecording"), carry(note, orphan).unsupported)
    }

    private fun carry(
        note: JournalNote.Audio,
        row: TranscriptionEntity,
    ) = NativeArchive3Transcripts.carry(listOf(note), listOf(row))

    private fun audio(carried: NativeArchive3Transcripts.Carried) = carried.notes.single() as JournalNote.Audio

    private fun recording() =
        JournalNote.Audio(
            uid = Uuid.parse("22222222-2222-2222-2222-222222222222"),
            mediaRef = "file:///private/recording.m4a",
            durationMs = 4_000,
            creationTimestamp = timestamp,
            lastUpdated = timestamp,
        )

    private fun row(
        note: JournalNote.Audio,
        status: TranscriptionStatus,
        document: TranscriptDocument?,
        text: String? = document?.plainText,
    ) = TranscriptionEntity(
        id = ROW_ID,
        noteId = note.uid,
        text = text,
        documentJson = document?.let { json.encodeToString(TranscriptDocument.serializer(), it) },
        revision = document?.revision ?: 0,
        mediaUri = note.mediaRef,
        mediaDurationMs = note.durationMs,
        status = status,
        errorMessage = "Provider detail that never travels".takeIf { status == TranscriptionStatus.FAILED },
        created = timestamp,
        lastUpdated = timestamp,
    )

    private fun document(
        status: TranscriptDocumentStatus,
        revision: Int,
    ) = TranscriptDocument(
        revision = revision,
        status = status,
        segments =
            listOf(
                TranscriptSegment(
                    "segment-0",
                    "We walked to the lake.",
                    0,
                    1_500,
                    source = TranscriptSource.LOCAL_LIVE,
                    isFinal = status == TranscriptDocumentStatus.FINAL,
                ),
            ),
    )

    private fun work(
        note: JournalNote.Audio,
        phase: Phase,
        base: Int?,
        attempts: Int,
    ) = NativeArchive3TranscriptionWork(ROW_ID, note.uid, phase, base, attempts)

    private companion object {
        val ROW_ID = Uuid.parse("44444444-4444-4444-4444-444444444444")
    }
}
