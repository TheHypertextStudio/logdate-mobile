package app.logdate.client.domain.restore.archive3

import app.logdate.client.domain.export.archive.ArchiveContainer
import app.logdate.client.domain.export.archive.ArchivePath
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.Sink
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NativeArchive31TranscriptionWorkTest {
    @Test
    fun `unfinished transcription work is admitted and reexported byte for byte`() {
        for ((status, phase) in listOf(
            "queued" to "QUEUED",
            "queued" to "RUNNING",
            "retry" to "RETRY",
            "paused" to "REFINING",
        )) {
            val files = fixture(work(status = status, phase = phase))
            val bundle = read(files)
            assertEquals("3.1", bundle.schemaVersion)
            assertEquals(1, bundle.transcriptionWork.size)
            val work = bundle.transcriptionWork.single().jsonObject
            assertEquals(JsonPrimitive(ENTRY_ID), work["entryId"])
            assertEquals(JsonPrimitive(status), work["status"])
            val emitted = linkedMapOf<String, ByteArray>()
            bundle.write({ Buffer().write(files.getValue(it)) }, container { path, bytes -> emitted[path] = bytes })
            assertEquals(files.keys, emitted.keys)
            files.forEach { (path, bytes) -> assertContentEquals(bytes, emitted[path], path) }
        }
    }

    @Test
    fun `version 3_1 without unfinished work carries no work document`() {
        val bundle = read(fixture(work = null))
        assertEquals("3.1", bundle.schemaVersion)
        assertTrue(bundle.transcriptionWork.isEmpty())
    }

    @Test
    fun `work document and its count must agree with the declared resources`() {
        val emptyDocument = fixture(work = null)
        emptyDocument["data/transcription-work.json"] = """{"transcriptionWork":[]}""".encodeToByteArray()
        seal(emptyDocument)
        assertFailsWith<IllegalArgumentException> { read(emptyDocument) }

        val missingDocument = fixture(work())
        missingDocument.remove("data/transcription-work.json")
        seal(missingDocument)
        assertFailsWith<IllegalArgumentException> { read(missingDocument) }

        val undercounted = fixture(work())
        undercounted.replaceText("manifest.json", "\"transcriptionWork\":1", "\"transcriptionWork\":0")
        assertFailsWith<IllegalArgumentException> { read(undercounted) }

        val missingSchema = fixture(work())
        missingSchema.remove("schema/transcription-work.schema.json")
        seal(missingSchema)
        assertFailsWith<IllegalArgumentException> { read(missingSchema) }
    }

    @Test
    fun `version 3_0 cannot carry unfinished work`() {
        val files = fixture(work())
        files["schema/manifest.schema.json"] = NativeArchive3Schemas.documents.getValue("manifest").encodeToByteArray()
        files.replaceText("manifest.json", "\"schemaVersion\":\"3.1\"", "\"schemaVersion\":\"3.0\"")
        assertFailsWith<IllegalArgumentException> { read(files) }
        files.replaceText("manifest.json", ",\"transcriptionWork\":1", "")
        assertFailsWith<IllegalArgumentException> { read(files) }
    }

    @Test
    fun `work that does not cover the carried recording exactly is refused`() {
        val otherHash = "0".repeat(64)
        val cases =
            listOf(
                work(originalHash = otherHash),
                work(plaintextHash = otherHash),
                work(entryId = "33333333-3333-3333-3333-333333333333"),
                work(status = "retry", phase = "QUEUED"),
                work(status = "paused", phase = "RETRY"),
                work(status = "queued", phase = "FUTURE_PHASE"),
                work(extra = ",\"message\":\"provider-sensitive-diagnostic\""),
                work(attempts = "-1"),
                work(retryAt = """{"kind":"instant","referenceSeconds":1.5}"""),
                work(baseRevision = "-1"),
                work(id = "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA"),
            )
        for (case in cases) {
            assertFailsWith<IllegalArgumentException>(case) { read(fixture(case)) }
        }
        val repeated = fixture(work())
        val single = work()
        val second = work(id = "44444444-4444-4444-8444-444444444444")
        repeated["data/transcription-work.json"] = """{"transcriptionWork":[$single,$second]}""".encodeToByteArray()
        repeated.replaceText("manifest.json", "\"transcriptionWork\":1", "\"transcriptionWork\":2")
        assertFailsWith<IllegalArgumentException> { read(repeated) }
    }

    @Test
    fun `work is refused for a recording that is not audio`() {
        val files = fixture(work())
        files.replaceText("data/notes.json", "\"type\":\"audio\"", "\"type\":\"video\"")
        assertFailsWith<IllegalArgumentException> { read(files) }
    }

    private fun work(
        id: String = "11111111-1111-4111-8111-111111111111",
        entryId: String = ENTRY_ID,
        status: String = "queued",
        phase: String = "QUEUED",
        originalHash: String = MEDIA_HASH,
        plaintextHash: String = MEDIA_HASH,
        attempts: String = "4",
        retryAt: String = """{"kind":"nativeDate","referenceSeconds":814953600.125}""",
        baseRevision: String = "null",
        extra: String = "",
    ) = """{"attempts":$attempts,"baseTranscriptRevision":$baseRevision,"entryId":"$entryId",""" +
        """"generation":{"mediaRevision":"","originalFileSHA256":"$originalHash","plaintextSHA256":"$plaintextHash"},""" +
        """"id":"$id","retryAt":$retryAt,"sourcePhase":"$phase","status":"$status"$extra}"""

    /** A 3.1 archive with one audio note. [work] is one transcription-work record, or null for none. */
    private fun fixture(work: String?): MutableMap<String, ByteArray> {
        val files =
            NativeArchive3Schemas.documents31
                .mapKeys { "schema/${it.key}.schema.json" }
                .mapValues { it.value.encodeToByteArray() }
                .toMutableMap()
        files["README.txt"] = "Native archive 3.1 fixture\n".encodeToByteArray()
        files["data/journals.json"] = """{"journals":[]}""".encodeToByteArray()
        files["data/drafts.json"] = """{"drafts":[]}""".encodeToByteArray()
        files[MEDIA_PATH] = MEDIA
        files["data/media.json"] =
            """{"files":[{"bytes":${MEDIA.size},"mediaType":"audio/wav","path":"$MEDIA_PATH","sha256":"$MEDIA_HASH"}]}"""
                .encodeToByteArray()
        files["data/notes.json"] =
            (
                """{"notes":[{"caption":"Retained caption","createdAt":"2026-10-23T00:00:00.123456789Z","id":"$ENTRY_ID",""" +
                    """"journalIds":[],"media":{"mediaType":"audio/wav","path":"$MEDIA_PATH","status":"included"},""" +
                    """"nativePrimaryJournalId":null,"transcript":{"revision":7,"segments":[{"endMs":1,"segmentId":"partial",""" +
                    """"startMs":0,"text":"Unfinished user speech"}],"status":"REFINING"},"type":"audio","updatedAt":null}]}"""
            ).encodeToByteArray()
        val contents =
            buildList {
                add("""{"mediaType":"text/plain","path":"README.txt","role":"readme"}""")
                val documents =
                    listOf(
                        "journals" to "journals",
                        "notes" to "notes",
                        "drafts" to "drafts",
                        "mediaInventory" to "media",
                    )
                for ((role, name) in documents) {
                    add(
                        """{"mediaType":"application/json","path":"data/$name.json","role":"$role","schema":"schema/$name.schema.json"}""",
                    )
                }
                if (work != null) {
                    add(
                        """{"mediaType":"application/json","path":"data/transcription-work.json","role":"transcriptionWork",""" +
                            """"schema":"schema/transcription-work.schema.json"}""",
                    )
                }
                add("""{"mediaType":"text/plain","path":"SHA256SUMS","role":"checksums"}""")
            }.joinToString(",")
        files["manifest.json"] =
            (
                """{"contents":[$contents],"counts":{"drafts":0,"hasProfile":false,"journals":0,"locationSamples":0,""" +
                    """"media":1,"notes":1,"places":0,"semanticPlaces":0,"transcriptionWork":${if (work == null) 0 else 1}},""" +
                    """"exportTimeZone":"UTC","exportedAt":"2026-12-04T00:00:00.000000000Z","format":"logdate-export",""" +
                    """"generator":{"name":"LogDate native archive writer","version":"3.1"},"owner":{},""" +
                    """"schemaVersion":"3.1","scope":{"complete":true,"omitted":[]}}"""
            ).encodeToByteArray()
        if (work !=
            null
        ) {
            files["data/transcription-work.json"] = """{"transcriptionWork":[$work]}""".encodeToByteArray()
        }
        seal(files)
        return files
    }

    private fun MutableMap<String, ByteArray>.replaceText(
        path: String,
        old: String,
        new: String,
    ) {
        val text = getValue(path).decodeToString()
        require(text.contains(old)) { "Fixture lacks $old" }
        this[path] = text.replace(old, new).encodeToByteArray()
        seal(this)
    }

    private fun read(files: Map<String, ByteArray>) =
        NativeArchive3Bundle.read(files.keys, { Buffer().write(files.getValue(it)) })

    private fun seal(files: MutableMap<String, ByteArray>) {
        files["SHA256SUMS"] =
            files
                .filterKeys { it != "SHA256SUMS" }
                .toSortedMap()
                .map { (path, bytes) -> "${bytes.toByteString().sha256().hex()}  $path\n" }
                .joinToString("")
                .encodeToByteArray()
    }

    private fun container(receive: (String, ByteArray) -> Unit) =
        object : ArchiveContainer {
            override fun entry(
                path: ArchivePath,
                compress: Boolean,
                write: (Sink) -> Unit,
            ) {
                val buffer = Buffer()
                write(buffer)
                receive(path.value, buffer.readByteArray())
            }
        }

    private companion object {
        const val ENTRY_ID = "22222222-2222-4222-8222-222222222222"
        const val MEDIA_PATH = "media/notes/$ENTRY_ID/original"
        val MEDIA = byteArrayOf(82, 73, 70, 70, 0, 0, 1, 0)
        val MEDIA_HASH: String = MEDIA.toByteString().sha256().hex()
    }
}
