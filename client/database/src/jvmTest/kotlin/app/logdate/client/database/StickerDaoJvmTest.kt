package app.logdate.client.database

import androidx.room.Room
import app.logdate.client.database.dao.StickerDao
import app.logdate.client.database.entities.StickerEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Exercises the sticker queries against a freshly created database, search triggers included. */
class StickerDaoJvmTest {
    private lateinit var databasePath: Path
    private lateinit var database: LogDateDatabase
    private val dao: StickerDao get() = database.stickerDao()

    @BeforeTest
    fun setUp() {
        databasePath = Files.createTempFile("logdate-stickers", ".db")
        Files.deleteIfExists(databasePath)
        database = getRoomDatabase(builder = Room.databaseBuilder<LogDateDatabase>(databasePath.absolutePathString()))
    }

    @AfterTest
    fun tearDown() {
        database.close()
        Files.deleteIfExists(databasePath)
        Files.deleteIfExists(databasePath.resolveSibling("${databasePath.fileName}-wal"))
        Files.deleteIfExists(databasePath.resolveSibling("${databasePath.fileName}-shm"))
    }

    @Test
    fun `upserting a sticker twice updates the same row`() =
        runTest {
            val sticker = sticker(label = "Cat")

            dao.upsert(sticker)
            dao.upsert(sticker.copy(label = "Sleepy cat", favorite = true))

            assertEquals(1, dao.observeStickers().first().size)
            assertEquals(sticker.copy(label = "Sleepy cat", favorite = true), dao.getSticker(sticker.id))
        }

    @Test
    fun `stickers are listed newest first`() =
        runTest {
            val older = sticker(createdAt = 1_000)
            val newer = sticker(createdAt = 2_000)
            dao.upsert(older)
            dao.upsert(newer)

            assertEquals(listOf(newer.id, older.id), dao.observeStickers().first().map { it.id })
        }

    @Test
    fun `media references list each artwork mask and source file once`() =
        runTest {
            dao.upsert(sticker(artworkUri = "file:///stickers/a.webp", maskUri = "file:///stickers/a-mask.webp"))
            dao.upsert(sticker(artworkUri = "file:///stickers/b.webp", maskUri = null))

            assertEquals(
                listOf("file:///media/photo.jpg", "file:///stickers/a-mask.webp", "file:///stickers/a.webp", "file:///stickers/b.webp"),
                dao.mediaReferences().sorted(),
            )
        }

    @Test
    fun `named stickers are searchable and follow renames`() =
        runTest {
            val cat = sticker(label = "Sleepy cat")
            dao.upsert(cat)

            assertEquals(listOf(cat.id.toString()), stickerResults("sleepy*"))

            dao.upsert(cat.copy(label = "Grumpy cat"))
            assertTrue(stickerResults("sleepy*").isEmpty())
            assertEquals(listOf(cat.id.toString()), stickerResults("grumpy*"))
        }

    private suspend fun stickerResults(query: String): List<String> =
        database
            .searchDao()
            .searchRanked(query, limit = 10)
            .filter { it.contentType == "sticker" }
            .map { it.uid }

    private fun sticker(
        createdAt: Long = 1_000,
        label: String? = null,
        artworkUri: String = "file:///stickers/${Uuid.random()}.webp",
        maskUri: String? = null,
    ) = StickerEntity(
        id = Uuid.random(),
        kind = "CUTOUT",
        artworkUri = artworkUri,
        artworkSha256 = "9f2c",
        artworkWidth = 640,
        artworkHeight = 480,
        maskUri = maskUri,
        sourceJson = """{"type":"cutout","mediaRef":"$SOURCE_PHOTO","engine":"manual"}""",
        sourceMediaRef = SOURCE_PHOTO,
        sourceNoteId = null,
        sourceCapturedAt = null,
        sourcePlaceId = null,
        sourcePlaceName = null,
        favorite = false,
        styleJson = "{}",
        styleVersion = 1,
        label = label,
        description = null,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        updatedAt = Instant.fromEpochMilliseconds(createdAt),
        syncVersion = 0,
    )

    private companion object {
        const val SOURCE_PHOTO = "file:///media/photo.jpg"
    }
}
