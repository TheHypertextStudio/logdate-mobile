package app.logdate.client.data.restore

import app.logdate.client.database.entities.TranscriptionEntity
import app.logdate.client.database.entities.TranscriptionStatus
import app.logdate.client.device.crypto.AndroidCryptoManager
import app.logdate.client.device.crypto.IdentityKeyManager
import app.logdate.client.device.identity.ExistingCanonicalOwner
import app.logdate.client.device.restore.PrivateOsCustodyRecord
import app.logdate.client.device.storage.SecureStorage
import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.domain.restore.archive3.NativeArchive3Bundle
import app.logdate.client.domain.restore.archive3.NativeArchive3Original
import app.logdate.client.domain.restore.archive3.NativeArchive3SnapshotInput
import app.logdate.client.domain.restore.archive3.NativeArchive3SnapshotWriter
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptDocumentStatus
import app.logdate.client.repository.transcription.TranscriptSegment
import app.logdate.client.repository.transcription.TranscriptSource
import app.logdate.client.repository.transcription.TranscriptSpeaker
import app.logdate.client.repository.transcription.TranscriptWord
import app.logdate.shared.model.Journal
import app.logdate.shared.model.profile.LogDateProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.source
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Recordings with a final transcript and with unfinished transcription, carried from Android transcription rows
 * into a 3.1 archive and bound private custody. The native Apple host test imports these exact bytes.
 */
class NativeIosTransferTranscriptInteropFixtureTest {
    @Test
    fun `android transcripts and unfinished work form the Apple input tree`() {
        runBlocking {
            val scratch = Files.createTempDirectory("native-ios-transcripts-").toFile()
            try {
                val root = File(scratch, "app/files/logdate-os-transfer")
                val archive = File(root, "archive")
                val journalId = Uuid.parse("11111111-1111-1111-1111-111111111111")
                val finishedId = Uuid.parse("66666666-6666-6666-6666-666666666666")
                val unfinishedId = Uuid.parse("77777777-7777-7777-7777-777777777777")
                val ownerId = "55555555-5555-5555-5555-555555555555"
                val timestamp = Instant.parse("2026-12-04T00:00:00Z")
                val recordings = mapOf(finishedId to wav(440.0), unfinishedId to wav(660.0))
                val notes =
                    recordings.keys.map { id ->
                        JournalNote.Audio(
                            uid = id,
                            mediaRef = "file:///private/recordings/$id.wav",
                            durationMs = 500,
                            creationTimestamp = timestamp,
                            lastUpdated = timestamp,
                        )
                    }
                val final =
                    TranscriptDocument(
                        revision = 2,
                        status = TranscriptDocumentStatus.FINAL,
                        language = "en-US",
                        segments =
                            listOf(
                                TranscriptSegment(
                                    "segment-0",
                                    "We walked to the lake.",
                                    0,
                                    450,
                                    words = listOf(TranscriptWord("We", "we", 0, 80, 0.9f, "speaker-1")),
                                    speakerId = "speaker-1",
                                    confidence = 0.9f,
                                    source = TranscriptSource.LOCAL_REFINEMENT,
                                    isFinal = true,
                                ),
                            ),
                        speakers = listOf(TranscriptSpeaker("speaker-1", "Me")),
                        createdAt = timestamp,
                        updatedAt = timestamp,
                    )
                val partial =
                    TranscriptDocument(
                        revision = 1,
                        status = TranscriptDocumentStatus.REFINING,
                        language = "en-US",
                        segments =
                            listOf(
                                TranscriptSegment("segment-0", "And then", 0, 200, source = TranscriptSource.LOCAL_LIVE),
                            ),
                    )
                val rows =
                    listOf(
                        row(
                            Uuid.parse("88888888-8888-8888-8888-888888888888"),
                            notes[0],
                            TranscriptionStatus.COMPLETED,
                            final,
                            timestamp,
                        ),
                        row(WORK_ID, notes[1], TranscriptionStatus.IN_PROGRESS, partial, timestamp),
                    )
                val carried = NativeArchive3Transcripts.carry(notes, rows)
                assertTrue(carried.unsupported.isEmpty())
                NativeArchive3SnapshotWriter.write(
                    NativeArchive3SnapshotInput(
                        exportedAt = timestamp.toString(),
                        journals =
                            listOf(
                                Journal(
                                    id = journalId,
                                    title = "December",
                                    created = timestamp,
                                    lastUpdated = timestamp,
                                ),
                            ),
                        notes = carried.notes,
                        journalIdsByNote = recordings.keys.associateWith { listOf(journalId) },
                        drafts = emptyList(),
                        profile = LogDateProfile(),
                        places = emptyList(),
                        locationHistory = emptyList(),
                        originals =
                            notes.map { note ->
                                val bytes = recordings.getValue(note.uid)
                                NativeArchive3Original(
                                    note.mediaRef,
                                    bytes.size.toLong(),
                                    bytes.toByteString().sha256().hex(),
                                ) {
                                    Buffer().write(bytes)
                                }
                            },
                        unsupportedPopulatedCategories = emptySet(),
                        validateContext = {},
                        transcriptionWork = carried.work,
                    ),
                    StagingDirectoryArchiveContainer(FileSystem.SYSTEM, archive.path.toPath()),
                )
                val names =
                    archive
                        .walkTopDown()
                        .filter(File::isFile)
                        .map { it.relativeTo(archive).invariantSeparatorsPath }
                        .toList()
                val bundle = NativeArchive3Bundle.read(names, { File(archive, it).source() })
                assertEquals("3.1", bundle.schemaVersion)
                val work = bundle.transcriptionWork.single().jsonObject
                assertEquals(unfinishedId.toString(), work.getValue("entryId").jsonPrimitive.content)
                assertEquals("paused", work.getValue("status").jsonPrimitive.content)
                assertEquals(
                    recordings
                        .getValue(unfinishedId)
                        .toByteString()
                        .sha256()
                        .hex(),
                    work
                        .getValue("generation")
                        .jsonObject
                        .getValue("originalFileSHA256")
                        .jsonPrimitive.content,
                )
                assertTrue(Json.encodeToString(bundle.notes).contains("We walked to the lake."))
                val identity = IdentityKeyManager(fixtureStorage(ownerId), AndroidCryptoManager())
                val custody = File(root, ".logdate-os-private/custody-v1.json")
                assertTrue(custody.parentFile!!.mkdirs())
                val record =
                    assertNotNull(
                        PrivateOsCustodyRecord.prepare(
                            transportFlags = 9,
                            transferId = Uuid.parse("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
                            sourceGeneration = ByteArray(32) { 7 },
                            owner = ExistingCanonicalOwner(ownerId, true),
                            checksumsFileSha256 = bundle.checksumsSha256,
                            manifestSha256 = bundle.manifestSha256,
                        ) { identity.snapshotExistingKeys(ownerId) { ByteArray(32) { 21 } } },
                    )
                record.withEncodedBytes { custody.writeBytes(it) }
                val emitted = mutableListOf<String>()
                emitNativeIosStagedFiles(root) { emitted += it.relativeTo(scratch).invariantSeparatorsPath }
                assertEquals(names.size + 1, emitted.size)
                System.getenv("LOGDATE_IOS_TRANSCRIPT_INTEROP_FIXTURE_OUTPUT")?.let { destination ->
                    val output = File(destination)
                    require(!output.exists()) { "Fixture destination must be new" }
                    check(output.mkdirs())
                    check(File(scratch, "app").copyRecursively(File(output, "app")))
                }
            } finally {
                check(scratch.deleteRecursively())
            }
        }
    }

    private fun row(
        id: Uuid,
        note: JournalNote.Audio,
        status: TranscriptionStatus,
        document: TranscriptDocument,
        timestamp: Instant,
    ) = TranscriptionEntity(
        id = id,
        noteId = note.uid,
        text = document.plainText,
        documentJson = Json.encodeToString(TranscriptDocument.serializer(), document),
        language = document.language,
        revision = document.revision,
        mediaUri = note.mediaRef,
        mediaDurationMs = note.durationMs,
        status = status,
        created = timestamp,
        lastUpdated = timestamp,
    )

    /** Half a second of 16 kHz mono PCM, a complete WAV the receiver can decode. */
    private fun wav(frequency: Double): ByteArray {
        val rate = 16_000
        val samples = rate / 2
        val buffer = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".encodeToByteArray()).putInt(36 + samples * 2).put("WAVE".encodeToByteArray())
        buffer
            .put("fmt ".encodeToByteArray())
            .putInt(16)
            .putShort(1)
            .putShort(1)
            .putInt(rate)
            .putInt(rate * 2)
            .putShort(2)
            .putShort(16)
        buffer.put("data".encodeToByteArray()).putInt(samples * 2)
        repeat(samples) { index ->
            buffer.putShort((Math.sin(2 * Math.PI * frequency * index / rate) * 8_000).toInt().toShort())
        }
        return buffer.array()
    }

    private fun fixtureStorage(ownerId: String) =
        object : SecureStorage {
            val values =
                mutableMapOf(
                    "identity_account_id_v1" to ownerId,
                    "identity_key_v1" to Base64.encode(ByteArray(32) { 20 }),
                    "media_payload_key_v1" to Base64.encode(ByteArray(32) { 21 }),
                )

            override suspend fun getString(key: String): String? = values[key]

            override suspend fun putString(
                key: String,
                value: String,
            ) {
                values[key] = value
            }

            override suspend fun remove(key: String) {
                values.remove(key)
            }

            override suspend fun clear() {
                values.clear()
            }

            override fun observeString(key: String): Flow<String?> = error("Read-only fixture")

            override fun observeAll(): Flow<Map<String, String>> = error("Read-only fixture")

            override suspend fun encrypt(data: ByteArray): ByteArray = error("Read-only fixture")

            override suspend fun decrypt(data: ByteArray): ByteArray? = error("Read-only fixture")
        }

    private companion object {
        val WORK_ID = Uuid.parse("99999999-9999-9999-9999-999999999999")
    }
}
