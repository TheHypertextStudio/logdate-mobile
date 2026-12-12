package app.logdate.client.domain.restore.archive3

import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import app.logdate.client.repository.transcription.TranscriptSegment
import app.logdate.client.repository.transcription.TranscriptSource
import app.logdate.shared.model.Journal
import app.logdate.shared.model.profile.LogDateProfile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class NativeArchive31SnapshotWriterTest {
    private val journalId = Uuid.parse("11111111-1111-1111-1111-111111111111")
    private val finished = Uuid.parse("22222222-2222-2222-2222-222222222222")
    private val unfinished = Uuid.parse("33333333-3333-3333-3333-333333333333")
    private val timestamp = Instant.parse("2026-12-04T00:00:00Z")

    @Test
    fun `transcripts travel on their notes in 3_0 when no work is unfinished`() =
        withArchive(work = emptyList()) { bundle, root ->
            assertEquals("3.0", bundle.schemaVersion)
            assertTrue(bundle.transcriptionWork.isEmpty())
            assertFalse(FileSystem.SYSTEM.exists(root / "data/transcription-work.json"))
            assertFalse(FileSystem.SYSTEM.exists(root / "schema/transcription-work.schema.json"))
            val transcript = note(bundle, finished).getValue("transcript").jsonObject
            assertEquals("FINAL", transcript.getValue("status").jsonPrimitive.content)
            assertEquals(
                "We walked to the lake.",
                transcript
                    .getValue("segments")
                    .jsonArray
                    .single()
                    .jsonObject
                    .getValue("text")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `unfinished work makes a 3_1 archive bound to the recording's archived bytes`() =
        withArchive(
            work =
                listOf(
                    NativeArchive3TranscriptionWork(
                        WORK_ID,
                        unfinished,
                        NativeArchive3TranscriptionWork.Phase.REFINING,
                        2,
                        0,
                    ),
                ),
        ) { bundle, root ->
            assertEquals("3.1", bundle.schemaVersion)
            assertTrue(FileSystem.SYSTEM.exists(root / "schema/transcription-work.schema.json"))
            val work = bundle.transcriptionWork.single().jsonObject
            val hash = recordingBytes(unfinished).toByteString().sha256().hex()
            assertEquals(WORK_ID.toString(), work.getValue("id").jsonPrimitive.content)
            assertEquals(unfinished.toString(), work.getValue("entryId").jsonPrimitive.content)
            assertEquals("paused", work.getValue("status").jsonPrimitive.content)
            assertEquals("REFINING", work.getValue("sourcePhase").jsonPrimitive.content)
            assertEquals(JsonPrimitive(2), work["baseTranscriptRevision"])
            assertEquals(JsonNull, work["retryAt"])
            assertEquals(JsonPrimitive(0), work["attempts"])
            val generation = work.getValue("generation").jsonObject
            assertEquals(
                listOf(hash, hash, hash),
                listOf("mediaRevision", "originalFileSHA256", "plaintextSHA256").map {
                    generation.getValue(it).jsonPrimitive.content
                },
            )
            assertEquals(
                "REFINING",
                note(bundle, unfinished)
                    .getValue("transcript")
                    .jsonObject
                    .getValue("status")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `each phase writes the status the 3_1 schema pairs with it`() {
        for ((phase, status) in listOf(
            "QUEUED" to "queued",
            "RUNNING" to "queued",
            "COMPLETED" to "queued",
            "RETRY" to "retry",
            "REFINING" to "paused",
        )) {
            withArchive(
                work =
                    listOf(
                        NativeArchive3TranscriptionWork(
                            WORK_ID,
                            unfinished,
                            NativeArchive3TranscriptionWork.Phase.valueOf(phase),
                            null,
                            1,
                        ),
                    ),
            ) { bundle, _ ->
                assertEquals(
                    status,
                    bundle.transcriptionWork
                        .single()
                        .jsonObject
                        .getValue("status")
                        .jsonPrimitive.content,
                )
            }
        }
    }

    @Test
    fun `work for a missing or repeated recording leaves no archive`() {
        val cases =
            listOf(
                listOf(
                    NativeArchive3TranscriptionWork(
                        WORK_ID,
                        Uuid.random(),
                        NativeArchive3TranscriptionWork.Phase.QUEUED,
                        null,
                        0,
                    ),
                ),
                listOf(
                    NativeArchive3TranscriptionWork(
                        WORK_ID,
                        unfinished,
                        NativeArchive3TranscriptionWork.Phase.QUEUED,
                        null,
                        0,
                    ),
                    NativeArchive3TranscriptionWork(
                        Uuid.random(),
                        unfinished,
                        NativeArchive3TranscriptionWork.Phase.RETRY,
                        null,
                        1,
                    ),
                ),
            )
        for (work in cases) {
            val parent = Files.createTempDirectory("logdate-archive31-refused").toFile()
            try {
                val root = parent.resolve("archive").absolutePath.toPath()
                assertFailsWith<IllegalArgumentException> {
                    runBlocking {
                        NativeArchive3SnapshotWriter.write(
                            input(work),
                            StagingDirectoryArchiveContainer(FileSystem.SYSTEM, root),
                        )
                    }
                }
                assertFalse(FileSystem.SYSTEM.exists(root))
            } finally {
                parent.deleteRecursively()
            }
        }
    }

    private fun withArchive(
        work: List<NativeArchive3TranscriptionWork>,
        check: (NativeArchive3Bundle, okio.Path) -> Unit,
    ) = runBlocking {
        val parent = Files.createTempDirectory("logdate-archive31-writer").toFile()
        try {
            val archive = parent.resolve("archive")
            val root = archive.absolutePath.toPath()
            NativeArchive3SnapshotWriter.write(input(work), StagingDirectoryArchiveContainer(FileSystem.SYSTEM, root))
            val names =
                archive
                    .walkTopDown()
                    .filter(File::isFile)
                    .map { it.relativeTo(archive).invariantSeparatorsPath }
                    .toList()
            check(NativeArchive3Bundle.read(names, { FileSystem.SYSTEM.source(root / it) }), root)
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun input(work: List<NativeArchive3TranscriptionWork>) =
        NativeArchive3SnapshotInput(
            exportedAt = timestamp.toString(),
            journals = listOf(Journal(id = journalId, title = "December", created = timestamp, lastUpdated = timestamp)),
            notes =
                listOf(
                    recording(
                        finished,
                        document("We walked to the lake.", TranscriptDocumentStatus.FINAL, revision = 1),
                    ),
                    recording(unfinished, document("And then", TranscriptDocumentStatus.REFINING, revision = 2)),
                ),
            journalIdsByNote = mapOf(finished to listOf(journalId), unfinished to listOf(journalId)),
            drafts = emptyList(),
            profile = LogDateProfile(),
            places = emptyList(),
            locationHistory = emptyList(),
            originals =
                listOf(finished, unfinished).map { id ->
                    val bytes = recordingBytes(id)
                    NativeArchive3Original(
                        reference(id),
                        bytes.size.toLong(),
                        bytes.toByteString().sha256().hex(),
                    ) { Buffer().write(bytes) }
                },
            unsupportedPopulatedCategories = emptySet(),
            validateContext = {},
            transcriptionWork = work,
        )

    private fun recording(
        id: Uuid,
        transcript: TranscriptDocument,
    ) = JournalNote.Audio(
        uid = id,
        mediaRef = reference(id),
        durationMs = 4_000,
        creationTimestamp = timestamp,
        lastUpdated = timestamp,
        transcript = transcript,
    )

    private fun document(
        text: String,
        status: TranscriptDocumentStatus,
        revision: Int,
    ) = TranscriptDocument(
        revision = revision,
        status = status,
        language = "en-US",
        segments =
            listOf(
                TranscriptSegment(
                    "segment-0",
                    text,
                    0,
                    1_500,
                    source = TranscriptSource.LOCAL_REFINEMENT,
                    isFinal = status == TranscriptDocumentStatus.FINAL,
                ),
            ),
    )

    private fun reference(id: Uuid) = "file:///private/recordings/$id.m4a"

    private fun recordingBytes(id: Uuid) = "recording $id".encodeToByteArray()

    private fun note(
        bundle: NativeArchive3Bundle,
        id: Uuid,
    ) = bundle.notes.map { it.jsonObject }.single { it.getValue("id").jsonPrimitive.content == id.toString() }

    private companion object {
        val WORK_ID = Uuid.parse("44444444-4444-4444-4444-444444444444")
    }
}
