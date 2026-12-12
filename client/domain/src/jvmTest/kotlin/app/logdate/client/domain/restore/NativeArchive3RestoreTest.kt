package app.logdate.client.domain.restore

import app.logdate.client.domain.export.ExportSchemaVersion
import app.logdate.client.domain.export.archive.ArchivePath
import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.domain.restore.RestoreArchiveTestFixtures.FakeMediaImporter
import app.logdate.client.domain.restore.archive3.NativeArchive3ExportSource
import app.logdate.client.domain.restore.archive3.NativeArchive3JournalRecord
import app.logdate.client.domain.restore.archive3.NativeArchive3MediaSource
import app.logdate.client.domain.restore.archive3.NativeArchive3TranscriptionWork
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.SerializableTextBlock
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A Mac or iPhone export is a native 3.x folder. These archives are sealed by the native writer from
 * records shaped the way the Apple writer shapes them, then zipped the way Finder's Compress does.
 */
internal class NativeArchive3RestoreTest : RestoreArchiveTestFixture() {
    private val parent = Files.createTempDirectory("logdate-native-restore").toFile()

    @AfterTest
    fun cleanUp() {
        parent.deleteRecursively()
    }

    @Test
    fun `a Finder-compressed Mac export restores journals, entries, media and drafts`() =
        runTest {
            val zip = finderZip()
            val archive = RestoreArchiveReader.readBytes(zip.keys) { zip[it] }

            val native = assertIs<RestoreArchiveBundle.V3>(archive)
            assertEquals("LogDate Export/", native.root)
            assertEquals(ExportSchemaVersion(3, 0), native.schemaVersion)
            ArchivePayloadValidator.validate(archive)

            val result =
                useCase.restore(
                    archive,
                    mediaImporter = FakeMediaImporter(mapOf(PHOTO_PATH to "content://restored/photo")),
                )

            assertEquals(ExportSchemaVersion(3, 0), result.metadata.version)
            assertEquals(1, result.journalsImported)
            assertEquals(2, result.notesImported)
            assertEquals(1, result.mediaImported)
            assertEquals(1, result.draftsImported)
            val journal = journalRepo.created.single()
            assertEquals("Trips", journal.title)
            assertEquals("", journal.description)
            assertEquals(Instant.fromEpochMilliseconds(JOURNAL_CREATED_MILLIS), journal.created)
            val text = notesRepo.created.filterIsInstance<JournalNote.Text>().single()
            assertEquals("Edited on the Mac", text.content)
            assertEquals(Instant.parse(TEXT_CREATED), text.creationTimestamp)
            assertEquals(Instant.parse(TEXT_UPDATED), text.lastUpdated)
            val photo = notesRepo.created.filterIsInstance<JournalNote.Image>().single()
            assertEquals("content://restored/photo", photo.mediaRefOrNull())
            assertEquals("Harbor at dusk", photo.caption)
            assertEquals(
                setOf(TEXT_ID to JOURNAL_ID, PHOTO_ID to JOURNAL_ID),
                contentRepo.links.map { (n, j) -> "$n" to "$j" }.toSet(),
            )
            val block =
                journalRepo.savedDrafts
                    .single()
                    .blocks
                    .single()
            assertEquals("Draft edited on the Mac", assertIs<SerializableTextBlock>(block).content)
        }

    @Test
    fun `an entry the Mac received from Android keeps its source time and shows the Mac's edit`() =
        runTest {
            val files =
                write(
                    notes =
                        listOf(
                            """{"id":"$TEXT_ID","type":"text","createdAt":"2026-09-10T00:26:40.5-07:00",
                            "updatedAt":"2026-09-10T08:00:00Z","text":"Written on Android","textFormat":"markdown",
                            "timeZone":"America/Los_Angeles","journalIds":[],"nativePrimaryJournalId":null,
                            "nativeDateSeconds":1789025200.5,"nativeUpdatedAt":"2026-09-11T00:00:00Z",
                            "nativeText":"Edited on the Mac","nativeSourceMetadataPresent":true,"sourceMedia":null}""",
                        ),
                    media = emptyList(),
                )
            val archive = RestoreArchiveReader.readBytes(files.keys) { files[it] }

            useCase.restore(archive)

            val note = assertIs<JournalNote.Text>(notesRepo.created.single())
            assertEquals("Edited on the Mac", note.content)
            assertEquals(Instant.parse("2026-09-10T07:26:40.5Z"), note.creationTimestamp)
            assertEquals(Instant.parse("2026-09-11T00:00:00Z"), note.lastUpdated)
        }

    @Test
    fun `an entry already on this device that changed later is kept`() =
        runTest {
            val local =
                JournalNote.Text(
                    uid = Uuid.parse(TEXT_ID),
                    creationTimestamp = Instant.parse(TEXT_CREATED),
                    lastUpdated = Instant.parse("2027-01-01T00:00:00Z"),
                    content = "Newer on Android",
                )
            notesRepo.existingNotes[local.uid] = local
            val zip = finderZip()
            val archive = RestoreArchiveReader.readBytes(zip.keys) { zip[it] }

            val result =
                useCase
                    .restore(
                        archive,
                        mediaImporter = FakeMediaImporter(mapOf(PHOTO_PATH to "content://restored/photo")),
                    )

            assertEquals(1, result.notesImported)
            assertEquals("Newer on Android", (notesRepo.existingNotes.getValue(local.uid) as JournalNote.Text).content)
        }

    @Test
    fun `an export read from a folder uses the same admission`() =
        runTest {
            // A folder copied through a non-Mac drive carries AppleDouble files beside each original.
            val files =
                write() +
                    mapOf(
                        "._manifest.json" to byteArrayOf(0, 5, 22, 7),
                        "media/notes/$PHOTO_ID/._original" to byteArrayOf(0, 5),
                    )
            val archive = RestoreArchiveReader.readBytes(files.keys) { files[it] }

            val native = assertIs<RestoreArchiveBundle.V3>(archive)
            assertEquals("", native.root)
            val photo = native.mediaIntegrity!!.getValue(PHOTO_PATH)
            assertEquals("image/jpeg", photo.mediaType)
            assertEquals(PHOTO.size.toLong(), photo.bytes)
        }

    @Test
    fun `unfinished transcription work stays behind and the archive still restores`() =
        runTest {
            val files =
                write(
                    notes = listOf(audioNote()),
                    media = listOf(media(AUDIO_PATH, "audio/wav", AUDIO)),
                    work =
                        listOf(
                            NativeArchive3TranscriptionWork(
                                Uuid.random(),
                                Uuid.parse(AUDIO_ID),
                                NativeArchive3TranscriptionWork.Phase.QUEUED,
                                null,
                                0,
                            ),
                        ),
                )
            val archive = RestoreArchiveReader.readBytes(files.keys) { files[it] }

            assertEquals(ExportSchemaVersion(3, 1), assertIs<RestoreArchiveBundle.V3>(archive).schemaVersion)
            val result =
                useCase
                    .restore(
                        archive,
                        mediaImporter = FakeMediaImporter(mapOf(AUDIO_PATH to "file:///restored/audio.wav")),
                    )

            assertEquals(1, result.notesImported)
            assertEquals("file:///restored/audio.wav", notesRepo.created.single().mediaRefOrNull())
        }

    @Test
    fun `a handwriting page restores as handwriting and 3_2 places and samples still restore`() =
        runTest {
            val files =
                write(
                    notes = listOf(macTextNote(), handwritingNote()),
                    media = listOf(media(INK_PATH, "application/vnd.logdate.handwriting+json", INK.encodeToByteArray())),
                    places = listOf(PLACE),
                    samples = listOf(SAMPLE),
                )
            val archive = RestoreArchiveReader.readBytes(files.keys) { files[it] }

            assertEquals(ExportSchemaVersion(3, 2), assertIs<RestoreArchiveBundle.V3>(archive).schemaVersion)
            ArchivePayloadValidator.validate(archive)
            val result = useCase.restore(archive)

            assertEquals(2, result.notesImported)
            assertEquals(0, result.mediaImported)
            val page = notesRepo.created.filterIsInstance<JournalNote.Handwriting>().single()
            assertEquals(Uuid.parse(INK_ID), page.uid)
            assertEquals(HandwritingDocument.decode(INK), page.document)
            assertEquals(null, page.unreadableContent)
            assertEquals(
                setOf(TEXT_ID to JOURNAL_ID, INK_ID to JOURNAL_ID),
                contentRepo.links.map { (n, j) -> "$n" to "$j" }.toSet(),
            )
        }

    @Test
    fun `changed bytes, undeclared files and files outside the folder fail admission`() {
        val corrupt = finderZip().toMutableMap()
        corrupt["LogDate Export/$PHOTO_PATH"] = byteArrayOf(1, 2, 3)
        assertFailsWith<IllegalArgumentException> { RestoreArchiveReader.readBytes(corrupt.keys) { corrupt[it] } }

        val extra = finderZip().toMutableMap()
        extra["LogDate Export/notes.txt"] = byteArrayOf(1)
        assertFailsWith<IllegalArgumentException> { RestoreArchiveReader.readBytes(extra.keys) { extra[it] } }

        val missing = write().toMutableMap()
        missing.remove(PHOTO_PATH)
        assertFailsWith<IllegalArgumentException> { RestoreArchiveReader.readBytes(missing.keys) { missing[it] } }
    }

    @Test
    fun `restore reads every 1x and 2x archive and only the native versions it pins`() {
        assertTrue(RestoreArchiveReader.canRestore(ExportSchemaVersion.V1_2))
        assertTrue(RestoreArchiveReader.canRestore(ExportSchemaVersion.V2_1))
        assertTrue(RestoreArchiveReader.canRestore(ExportSchemaVersion(3, 0)))
        assertTrue(RestoreArchiveReader.canRestore(ExportSchemaVersion(3, 1)))
        assertTrue(RestoreArchiveReader.canRestore(ExportSchemaVersion(3, 2)))
        assertFalse(RestoreArchiveReader.canRestore(ExportSchemaVersion(3, 9)))
        assertFalse(RestoreArchiveReader.canRestore(ExportSchemaVersion(4, 0)))
    }

    @Test
    fun `a native manifest with transcription work previews its counts`() {
        val files =
            write(
                notes = listOf(audioNote()),
                media = listOf(media(AUDIO_PATH, "audio/wav", AUDIO)),
                work =
                    listOf(
                        NativeArchive3TranscriptionWork(
                            Uuid.random(),
                            Uuid.parse(AUDIO_ID),
                            NativeArchive3TranscriptionWork.Phase.RETRY,
                            null,
                            1,
                        ),
                    ),
            )
        val manifest = RestoreArchiveReader.previewJson(files.keys) { files[it]?.decodeToString() }!!

        val preview = PreviewArchiveUseCase().preview(manifest)

        assertEquals(ExportSchemaVersion(3, 1), preview.version)
        assertEquals(1, preview.stats.noteCount)
        assertEquals(1, preview.stats.mediaCount)
    }

    private fun finderZip(): Map<String, ByteArray> =
        buildMap {
            put("LogDate Export/", ByteArray(0))
            write().forEach { (path, bytes) -> put("LogDate Export/$path", bytes) }
            put("LogDate Export/.DS_Store", byteArrayOf(0, 0, 0, 1))
            put("__MACOSX/LogDate Export/._manifest.json", byteArrayOf(0, 5, 22, 7))
        }

    /** Seals an archive with the native writer and returns its files by path. */
    private fun write(
        notes: List<String> = listOf(macTextNote(), macPhotoNote()),
        media: List<NativeArchive3MediaSource> = listOf(media(PHOTO_PATH, "image/jpeg", PHOTO)),
        work: List<NativeArchive3TranscriptionWork> = emptyList(),
        places: List<String> = emptyList(),
        samples: List<String> = emptyList(),
    ): Map<String, ByteArray> {
        val root = parent.resolve(Uuid.random().toString()).absolutePath.toPath()
        val bundle =
            app.logdate.client.domain.restore.archive3.NativeArchive3Writer.write(
                NativeArchive3ExportSource(
                    exportedAt = "2026-12-04T20:00:00.000000000Z",
                    journals =
                        listOf(
                            NativeArchive3JournalRecord(
                                JOURNAL_ID,
                                "Trips",
                                null,
                                null,
                                null,
                                null,
                                JOURNAL_CREATED_MILLIS,
                            ),
                        ),
                    notes = JsonArray(notes.map { Json.parseToJsonElement(it) }),
                    drafts = Json.parseToJsonElement("[${macDraft()}]").jsonArray,
                    media = media,
                    transcriptionWork = work,
                    places = JsonArray(places.map { Json.parseToJsonElement(it) }),
                    locationSamples = samples.map { Json.parseToJsonElement(it).jsonObject },
                ),
                StagingDirectoryArchiveContainer(FileSystem.SYSTEM, root),
            )
        assertTrue(bundle.schemaVersion.startsWith("3."))
        return FileSystem.SYSTEM
            .listRecursively(root)
            .filter { FileSystem.SYSTEM.metadata(it).isRegularFile }
            .associate {
                it.relativeTo(root).segments.joinToString("/") to FileSystem.SYSTEM.read(it) { readByteArray() }
            }
    }

    private fun media(
        path: String,
        type: String,
        bytes: ByteArray,
    ) =
        NativeArchive3MediaSource(ArchivePath.of(path), type, bytes.size.toLong(), bytes.toByteString().sha256().hex()) {
            Buffer().write(bytes)
        }

    /** A Mac-native text entry: no source metadata, text edited after it was written. */
    private fun macTextNote() =
        """{"id":"$TEXT_ID","type":"text","createdAt":"$TEXT_CREATED","updatedAt":"$TEXT_UPDATED",
        "text":"Edited on the Mac","textFormat":"markdown","journalIds":["$JOURNAL_ID"],"nativePrimaryJournalId":"$JOURNAL_ID",
        "nativeDateSeconds":1790000000.25,"nativeUpdatedAt":"$TEXT_UPDATED","nativeText":"Edited on the Mac",
        "nativeSourceMetadataPresent":false}"""

    private fun macPhotoNote() =
        """{"id":"$PHOTO_ID","type":"image","createdAt":"2026-09-21T14:13:20.000000000Z","updatedAt":null,
        "caption":"Harbor at dusk","journalIds":["$JOURNAL_ID"],"nativePrimaryJournalId":"$JOURNAL_ID",
        "nativeDateSeconds":1790000000.0,"nativeUpdatedAt":null,"nativeText":"Harbor at dusk",
        "nativeSourceMetadataPresent":false,"nativeOriginalFileName":"IMG_0001.jpeg",
        "media":{"status":"included","path":"$PHOTO_PATH","mediaType":"image/jpeg"}}"""

    private fun audioNote() =
        """{"id":"$AUDIO_ID","type":"audio","createdAt":"2026-09-21T14:13:20.000000000Z","updatedAt":null,
        "caption":"","journalIds":[],"nativePrimaryJournalId":null,"durationMs":1000,
        "nativeDateSeconds":1790000000.0,"nativeUpdatedAt":null,"nativeText":"","nativeSourceMetadataPresent":false,
        "media":{"status":"included","path":"$AUDIO_PATH","mediaType":"audio/wav"}}"""

    /** A page of ink; its original is the ink document itself. */
    private fun handwritingNote() =
        """{"id":"$INK_ID","type":"handwriting","createdAt":"2026-09-21T14:13:20Z","updatedAt":"2026-09-21T14:13:20Z",
        "caption":"","journalIds":["$JOURNAL_ID"],"nativePrimaryJournalId":"$JOURNAL_ID",
        "media":{"status":"included","path":"$INK_PATH","mediaType":"application/vnd.logdate.handwriting+json"}}"""

    private fun macDraft() =
        """{"id":"$DRAFT_ID","journalIds":[],"createdAt":"2026-09-21T14:13:20Z","updatedAt":"2026-09-21T14:20:00Z",
        "blocks":[{"id":"$BLOCK_ID","type":"text","timestamp":"2026-09-21T14:13:20Z","text":"Draft"}],
        "nativeEditedText":[{"blockId":"$BLOCK_ID","text":"Draft edited on the Mac"}]}"""

    private companion object {
        const val JOURNAL_ID = "11111111-1111-4111-8111-111111111111"
        const val TEXT_ID = "22222222-2222-4222-8222-222222222222"
        const val PHOTO_ID = "33333333-3333-4333-8333-333333333333"
        const val AUDIO_ID = "44444444-4444-4444-8444-444444444444"
        const val DRAFT_ID = "55555555-5555-4555-8555-555555555555"
        const val BLOCK_ID = "66666666-6666-4666-8666-666666666666"
        const val JOURNAL_CREATED_MILLIS = 1_788_000_000_000
        const val TEXT_CREATED = "2026-09-21T14:13:20.250000000Z"
        const val TEXT_UPDATED = "2026-09-22T08:00:00Z"
        const val PHOTO_PATH = "media/notes/$PHOTO_ID/original"
        const val AUDIO_PATH = "media/notes/$AUDIO_ID/original"
        const val INK_ID = "77777777-7777-4777-8777-777777777777"
        const val INK_PATH = "media/handwriting/$INK_ID.json"
        const val INK =
            """{"version":1,"width":720.0,"height":960.0,"strokes":[{"id":"88888888-8888-4888-8888-888888888888",""" +
                """"tool":"highlighter","color":"#FFD60A80","width":18.0,"points":[{"x":30.0,"y":90.0,"pressure":0.4},""" +
                """{"x":220.0,"y":90.0,"pressure":1.0}],"x":2.0,"y":-1.5,"rotation":3.0,"scaleX":1.25,"scaleY":1.0,"zIndex":1}]}"""
        const val PLACE =
            """{"id":"99999999-9999-4999-8999-999999999999","name":"Trailhead cafe","latitude":36.1,"longitude":-115.2,""" +
                """"radiusMeters":75.0,"category":"cafe"}"""
        const val SAMPLE =
            """{"timestamp":"2026-12-04T00:00:00Z","loggedAt":"2026-12-04T00:00:00Z","latitude":36.1,"longitude":-115.2,""" +
                """"altitudeMeters":610.0,"accuracyMeters":6.0,"confidence":0.9,"isGenuine":true,"isMock":false,""" +
                """"capturePipeline":"LEGACY","captureSource":"BACKGROUND_PERIODIC","sampleId":"sample-1","userId":"owner",""" +
                """"deviceId":"pixel","provider":"fused","speedAccuracyMetersPerSecond":0.5,"verticalAccuracyMeters":3.25,""" +
                """"elapsedRealtimeNanos":987654321000}"""
        val PHOTO =
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(64) { it.toByte() }
        val AUDIO = "RIFF".encodeToByteArray() + ByteArray(4) + "WAVE".encodeToByteArray() + ByteArray(32)
    }
}
