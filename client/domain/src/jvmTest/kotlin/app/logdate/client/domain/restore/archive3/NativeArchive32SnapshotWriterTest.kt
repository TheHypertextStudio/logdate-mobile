package app.logdate.client.domain.restore.archive3

import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.location.LocationHistoryItem
import app.logdate.shared.model.AltitudeUnit
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.HandwritingPoint
import app.logdate.shared.model.HandwritingStroke
import app.logdate.shared.model.Journal
import app.logdate.shared.model.Location
import app.logdate.shared.model.LocationAltitude
import app.logdate.shared.model.Place
import app.logdate.shared.model.profile.LogDateProfile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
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

class NativeArchive32SnapshotWriterTest {
    private val journalId = Uuid.parse("11111111-1111-1111-1111-111111111111")
    private val textId = Uuid.parse("22222222-2222-2222-2222-222222222222")
    private val inkId = Uuid.parse("33333333-3333-3333-3333-333333333333")
    private val placeId = Uuid.parse("44444444-4444-4444-4444-444444444444")
    private val timestamp = Instant.parse("2026-12-04T00:00:00Z")
    private val ink =
        HandwritingDocument(
            height = 1200f,
            strokes =
                listOf(
                    HandwritingStroke(
                        id = Uuid.parse("55555555-5555-5555-5555-555555555555"),
                        tool = "highlighter",
                        color = "#7C42F5",
                        width = 17.5f,
                        points = listOf(HandwritingPoint(4.25f, 100.5f, 0.23f), HandwritingPoint(8.5f, 130.75f)),
                        rotation = 2f,
                        zIndex = 4,
                    ),
                ),
        )

    @Test
    fun `a journal with nothing new still writes 3_0`() =
        withArchive(input()) { bundle, root ->
            assertEquals("3.0", bundle.schemaVersion)
            assertFalse(FileSystem.SYSTEM.exists(root / "schema/handwriting.schema.json"))
        }

    @Test
    fun `location reading detail travels in 3_2`() =
        withArchive(input(history = listOf(sample(detail = true), sample(detail = false)))) { bundle, root ->
            assertEquals("3.2", bundle.schemaVersion)
            assertTrue(FileSystem.SYSTEM.exists(root / "schema/handwriting.schema.json"))
            val (detailed, plain) = bundle.locationSamples
            assertEquals(JsonPrimitive("fused"), detailed["provider"])
            assertEquals(JsonPrimitive(0.5), detailed["speedAccuracyMetersPerSecond"])
            assertEquals(JsonPrimitive(3.25), detailed["verticalAccuracyMeters"])
            assertEquals(JsonPrimitive(987_654_321_000L), detailed["elapsedRealtimeNanos"])
            assertTrue(NativeArchive3Writer.locationDetailFields.none { it in plain })
            assertEquals(JsonPrimitive(0), manifest(root).getValue("counts").jsonObject["transcriptionWork"])
        }

    @Test
    fun `a place category travels in 3_2`() =
        withArchive(input(places = listOf(place("cafe")))) { bundle, _ ->
            assertEquals("3.2", bundle.schemaVersion)
            assertEquals(JsonPrimitive("cafe"), bundle.places.single().jsonObject["category"])
        }

    @Test
    fun `a handwriting note travels in 3_2 with its ink as the original`() =
        withArchive(input(notes = listOf(textNote(), inkNote()))) { bundle, root ->
            assertEquals("3.2", bundle.schemaVersion)
            val note = bundle.notes.map { it.jsonObject }.single { it["id"] == JsonPrimitive(inkId.toString()) }
            assertEquals("handwriting", note.getValue("type").jsonPrimitive.content)
            assertFalse("handwriting" in note || "unreadableHandwriting" in note || "text" in note)
            val media = note.getValue("media").jsonObject
            assertEquals(NATIVE_HANDWRITING_MEDIA_TYPE, media.getValue("mediaType").jsonPrimitive.content)
            val path = media.getValue("path").jsonPrimitive.content
            assertEquals("media/handwriting/$inkId.json", path)
            val written = FileSystem.SYSTEM.read(root / path) { readUtf8() }
            assertEquals(ink, HandwritingDocument.decode(written))
            // Every field is explicit, so a receiver never depends on Android's defaults.
            val stroke =
                Json
                    .parseToJsonElement(written)
                    .jsonObject["strokes"]!!
                    .jsonArray
                    .single()
                    .jsonObject
            assertEquals(
                setOf("id", "tool", "color", "width", "points", "x", "y", "rotation", "scaleX", "scaleY", "zIndex"),
                stroke.keys,
            )
        }

    @Test
    fun `unreadable handwriting leaves no archive`() {
        val parent = Files.createTempDirectory("logdate-archive32-refused").toFile()
        try {
            val root = parent.resolve("archive").absolutePath.toPath()
            assertFailsWith<IllegalArgumentException> {
                runBlocking {
                    NativeArchive3SnapshotWriter.write(
                        input(notes = listOf(inkNote().copy(unreadableContent = """{"version":2}"""))),
                        StagingDirectoryArchiveContainer(FileSystem.SYSTEM, root),
                    )
                }
            }
            assertFalse(FileSystem.SYSTEM.exists(root))
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun `3_2 content is refused under an older version`() =
        withArchive(
            input(notes = listOf(inkNote()), places = listOf(place("home")), history = listOf(sample(detail = true))),
        ) { _, root ->
            val names = names(root)
            for (version in listOf("3.0", "3.1")) {
                val relabelled = relabel(root, version)
                assertFailsWith<IllegalArgumentException> {
                    NativeArchive3Bundle.read(names, {
                        relabelled[it]?.let { bytes -> okio.Buffer().write(bytes) }
                            ?: FileSystem.SYSTEM.source(root / it)
                    })
                }
            }
        }

    @Test
    fun `the reader refuses ink that is not a handwriting document`() =
        withArchive(input(notes = listOf(inkNote()))) { _, root ->
            val path = "media/handwriting/$inkId.json"
            for (bad in listOf(
                """{"version":1,"width":720.0,"height":960.0,"strokes":[]""",
                """{"version":1,"width":0.0,"height":960.0,"strokes":[]}""",
            )) {
                val replaced = replace(root, path, bad.encodeUtf8().toByteArray())
                assertFailsWith<IllegalArgumentException> {
                    NativeArchive3Bundle.read(names(root), {
                        replaced[it]?.let { bytes -> okio.Buffer().write(bytes) }
                            ?: FileSystem.SYSTEM.source(root / it)
                    })
                }
            }
        }

    @Test
    fun `the reader refuses a photo that claims to be ink`() =
        withArchive(input(notes = listOf(inkNote()))) { _, root ->
            val notes =
                FileSystem.SYSTEM
                    .read(
                        root / "data/notes.json",
                    ) { readUtf8() }
                    .replace("\"type\":\"handwriting\"", "\"type\":\"image\"")
            val replaced = replace(root, "data/notes.json", notes.encodeToByteArray())
            assertFailsWith<IllegalArgumentException> {
                NativeArchive3Bundle.read(names(root), {
                    replaced[it]?.let { bytes -> okio.Buffer().write(bytes) }
                        ?: FileSystem.SYSTEM.source(root / it)
                })
            }
        }

    @Test
    fun `both apps pin the same 3_x schema bytes`() {
        // NativeArchive32Tests.schemasMatchAndroid in the Apple app checks the same digests.
        assertEquals(
            mapOf(
                "3.0" to "8481722147ba5ffdfef2b4b6036845b0f3d1fcf3d30ec69fdfb329c0c14b1c6f",
                "3.1" to "3c0e74333397e7f1bb2de4cf6c5fe7b548c63464b4b7ca1b78ccfaa3a14d1b4e",
                "3.2" to "1928c9ab826622d186eda22197ae2946d880f3c7a80cbc21e9031ac6875a4b75",
            ),
            listOf("3.0", "3.1", "3.2").associateWith {
                schemaDigest(checkNotNull(NativeArchive3Schemas.forVersion(it)))
            },
        )
    }

    private fun schemaDigest(schemas: Map<String, String>): String =
        schemas
            .toSortedMap()
            .entries
            .joinToString("") { (name, text) -> "$name\u0000$text\u0000" }
            .encodeUtf8()
            .sha256()
            .hex()

    private fun relabel(
        root: Path,
        version: String,
    ): Map<String, ByteArray> {
        val manifest =
            FileSystem.SYSTEM
                .read(root / "manifest.json") { readUtf8() }
                .replace("\"schemaVersion\":\"3.2\"", "\"schemaVersion\":\"$version\"")
                .let { if (version == "3.0") it.replace(",\"transcriptionWork\":0", "") else it }
        return replace(root, "manifest.json", manifest.encodeToByteArray())
    }

    /** Swaps one file's bytes and re-records its checksum, so only the content check can refuse it. */
    private fun replace(
        root: Path,
        path: String,
        bytes: ByteArray,
    ): Map<String, ByteArray> {
        val digest =
            okio.ByteString
                .of(*bytes)
                .sha256()
                .hex()
        val sums =
            FileSystem.SYSTEM.read(root / "SHA256SUMS") { readUtf8() }.lines().joinToString("\n") { line ->
                if (line.endsWith("  $path")) "$digest  $path" else line
            }
        return mapOf(path to bytes, "SHA256SUMS" to sums.encodeToByteArray())
    }

    private fun manifest(root: Path): JsonObject =
        Json
            .parseToJsonElement(
                FileSystem.SYSTEM.read(root / "manifest.json") {
                    readUtf8()
                },
            ).jsonObject

    private fun names(root: Path): List<String> {
        val archive = File(root.toString())
        return archive
            .walkTopDown()
            .filter(File::isFile)
            .map { it.relativeTo(archive).invariantSeparatorsPath }
            .toList()
    }

    private fun withArchive(
        input: NativeArchive3SnapshotInput,
        check: (NativeArchive3Bundle, Path) -> Unit,
    ) = runBlocking {
        val parent = Files.createTempDirectory("logdate-archive32-writer").toFile()
        try {
            val root = parent.resolve("archive").absolutePath.toPath()
            NativeArchive3SnapshotWriter.write(input, StagingDirectoryArchiveContainer(FileSystem.SYSTEM, root))
            check(NativeArchive3Bundle.read(names(root), { FileSystem.SYSTEM.source(root / it) }), root)
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun input(
        notes: List<JournalNote> = listOf(textNote()),
        places: List<Place.UserDefined> = emptyList(),
        history: List<LocationHistoryItem> = emptyList(),
    ) = NativeArchive3SnapshotInput(
        exportedAt = timestamp.toString(),
        journals = listOf(Journal(id = journalId, title = "December", created = timestamp, lastUpdated = timestamp)),
        notes = notes,
        journalIdsByNote = notes.associate { it.uid to listOf(journalId) },
        drafts = emptyList(),
        profile = LogDateProfile(),
        places = places,
        placeSourceTimes = places.associate { it.id to (1_000L to 2_000L) },
        locationHistory = history,
        originals = emptyList(),
        unsupportedPopulatedCategories = emptySet(),
        validateContext = {},
    )

    private fun textNote() =
        JournalNote.Text(uid = textId, content = "Lake day", creationTimestamp = timestamp, lastUpdated = timestamp)

    private fun inkNote() =
        JournalNote.Handwriting(uid = inkId, creationTimestamp = timestamp, lastUpdated = timestamp, document = ink)

    private fun place(category: String) =
        Place
            .UserDefined(
                id = placeId,
                displayName = "Corner cafe",
                lat = 36.1,
                lng = -115.2,
                radiusMeters = 50.0,
                category = category,
            )

    private fun sample(detail: Boolean) =
        LocationHistoryItem(
            sampleId = if (detail) "detailed" else "plain",
            userId = "owner",
            deviceId = "phone",
            timestamp = timestamp,
            location = Location(36.0, -115.0, LocationAltitude(12.0, AltitudeUnit.METERS)),
            confidence = 1f,
            isGenuine = true,
            accuracyMeters = 8f,
            provider = "fused".takeIf { detail },
            speedAccuracyMetersPerSecond = 0.5f.takeIf { detail },
            verticalAccuracyMeters = 3.25f.takeIf { detail },
            elapsedRealtimeNanos = 987_654_321_000L.takeIf { detail },
        )
}
