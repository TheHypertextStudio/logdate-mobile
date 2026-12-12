package app.logdate.client.data.restore

import app.logdate.client.device.crypto.AndroidCryptoManager
import app.logdate.client.device.crypto.IdentityKeyManager
import app.logdate.client.device.identity.ExistingCanonicalOwner
import app.logdate.client.device.restore.PrivateOsCustodyRecord
import app.logdate.client.device.storage.SecureStorage
import app.logdate.client.domain.export.archive.StagingDirectoryArchiveContainer
import app.logdate.client.domain.restore.archive3.NativeArchive3Bundle
import app.logdate.client.domain.restore.archive3.NativeArchive3SnapshotInput
import app.logdate.client.domain.restore.archive3.NativeArchive3SnapshotWriter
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.source
import java.io.File
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A journal with a handwriting note, a saved place with a category and location samples with reading detail,
 * written as archive 3.2 with bound private custody. The native Apple host test imports these exact bytes.
 */
class NativeIosTransfer32InteropFixtureTest {
    @Test
    fun `handwriting, place categories and location detail form the Apple input tree`() {
        runBlocking {
            val scratch = Files.createTempDirectory("native-ios-archive32-").toFile()
            try {
                val root = File(scratch, "app/files/logdate-os-transfer")
                val archive = File(root, "archive")
                val journalId = Uuid.parse("11111111-1111-1111-1111-111111111111")
                val textId = Uuid.parse("22222222-2222-2222-2222-222222222222")
                val inkId = Uuid.parse("33333333-3333-3333-3333-333333333333")
                val placeId = Uuid.parse("44444444-4444-4444-4444-444444444444")
                val ownerId = "55555555-5555-5555-5555-555555555555"
                val timestamp = Instant.parse("2026-12-04T00:00:00Z")
                val ink =
                    HandwritingDocument(
                        width = 720f,
                        height = 960f,
                        strokes =
                            listOf(
                                HandwritingStroke(
                                    id = Uuid.parse("66666666-6666-6666-6666-666666666666"),
                                    tool = "pen",
                                    color = "#1B1B1F",
                                    width = 4.5f,
                                    points =
                                        listOf(
                                            HandwritingPoint(40f, 80f, 0.4f),
                                            HandwritingPoint(200.5f, 96.25f, 0.8f),
                                        ),
                                ),
                                HandwritingStroke(
                                    id = Uuid.parse("77777777-7777-7777-7777-777777777777"),
                                    tool = "highlighter",
                                    color = "#FFD60A80",
                                    width = 18f,
                                    points = listOf(HandwritingPoint(30f, 90f), HandwritingPoint(220f, 90f)),
                                    x = 2f,
                                    y = -1.5f,
                                    rotation = 3f,
                                    scaleX = 1.25f,
                                    zIndex = 1,
                                ),
                            ),
                    )
                val notes =
                    listOf(
                        JournalNote.Text(
                            uid = textId,
                            content = "Sketched the trail.",
                            creationTimestamp = timestamp,
                            lastUpdated = timestamp,
                        ),
                        JournalNote
                            .Handwriting(
                                uid = inkId,
                                creationTimestamp = timestamp,
                                lastUpdated = timestamp,
                                document = ink,
                            ),
                    )
                val sample =
                    LocationHistoryItem(
                        sampleId = "sample-1",
                        userId = ownerId,
                        deviceId = "pixel",
                        timestamp = timestamp,
                        location = Location(36.1, -115.2, LocationAltitude(610.0, AltitudeUnit.METERS)),
                        confidence = 0.9f,
                        isGenuine = true,
                        accuracyMeters = 6f,
                        provider = "fused",
                        speedAccuracyMetersPerSecond = 0.5f,
                        verticalAccuracyMeters = 3.25f,
                        elapsedRealtimeNanos = 987_654_321_000L,
                    )
                NativeArchive3SnapshotWriter.write(
                    NativeArchive3SnapshotInput(
                        exportedAt = timestamp.toString(),
                        journals =
                            listOf(
                                Journal(id = journalId, title = "Trail", created = timestamp, lastUpdated = timestamp),
                            ),
                        notes = notes,
                        journalIdsByNote = notes.associate { it.uid to listOf(journalId) },
                        drafts = emptyList(),
                        profile = LogDateProfile(),
                        places =
                            listOf(
                                Place
                                    .UserDefined(
                                        placeId,
                                        "Trailhead cafe",
                                        36.1,
                                        -115.2,
                                        radiusMeters = 75.0,
                                        category = "cafe",
                                    ),
                            ),
                        placeSourceTimes = mapOf(placeId to (1_000L to 2_000L)),
                        locationHistory =
                            listOf(
                                sample,
                                sample.copy(sampleId = "sample-2", provider = null, elapsedRealtimeNanos = null),
                            ),
                        originals = emptyList(),
                        unsupportedPopulatedCategories = emptySet(),
                        validateContext = {},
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
                assertEquals("3.2", bundle.schemaVersion)
                assertEquals(JsonPrimitive("cafe"), bundle.places.single().jsonObject["category"])
                assertEquals(JsonPrimitive("fused"), bundle.locationSamples.first()["provider"])
                assertEquals(ink, HandwritingDocument.decode(File(archive, "media/handwriting/$inkId.json").readText()))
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
                System.getenv("LOGDATE_IOS_ARCHIVE32_INTEROP_FIXTURE_OUTPUT")?.let { destination ->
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
