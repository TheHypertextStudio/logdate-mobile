package app.logdate.client.data.stickers

import androidx.room.Room
import app.logdate.client.data.fakes.RecordingMediaClaimFence
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.dao.StickerDao
import app.logdate.client.database.entities.StickerEntity
import app.logdate.client.database.getRoomDatabase
import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.media.storage.StoredMediaReferences
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Exercises the sticker repository against the real tables. */
class OfflineFirstStickerRepositoryTest {
    private lateinit var file: Path
    private lateinit var database: LogDateDatabase
    private val media = InMemoryMediaManager()
    private var currentTime = Instant.parse("2026-10-09T12:00:00Z")
    private val clock =
        object : Clock {
            override fun now(): Instant = currentTime
        }

    @BeforeTest
    fun setUp() {
        file = Files.createTempFile("logdate-stickers-", ".db")
        database = getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(file.toString()))
    }

    @AfterTest
    fun tearDown() {
        database.close()
        Files.deleteIfExists(file)
    }

    @Test
    fun `a new sticker is saved unfavorited with the default style`() =
        runTest {
            val created = repository().createSticker(newSticker())

            assertEquals(currentTime, created.createdAt)
            assertEquals(currentTime, created.updatedAt)
            assertFalse(created.favorite)
            assertEquals(StickerStyle.Default, created.style)
            assertNull(created.label)
            assertEquals(listOf(created), repository().observeStickers().first())
        }

    @Test
    fun `stickers are observed newest first`() =
        runTest {
            val first = repository().createSticker(newSticker())
            currentTime += 1.minutes
            val second = repository().createSticker(newSticker())

            assertEquals(listOf(second.id, first.id), repository().observeStickers().first().map { it.id })
        }

    @Test
    fun `sticker media owner writes execute inside the media claim fence`() =
        runTest {
            val fence = RecordingMediaClaimFence()
            val dao =
                object : StickerDao by database.stickerDao() {
                    override suspend fun upsert(sticker: StickerEntity) {
                        assertTrue(fence.isInsideClaim)
                        database.stickerDao().upsert(sticker)
                    }
                }
            val repository = OfflineFirstStickerRepository(dao, media, StoredMediaReferences.Unchanged, mediaClaimFence = fence)

            val created = repository.createSticker(newSticker())
            repository.replaceSourceMedia(created.id, "file:///media/cat-copy.jpg")

            assertEquals(2, fence.claims)
        }

    @Test
    fun `stickers store their files under the canonical spelling`() =
        runTest {
            val created =
                repository(library).createSticker(
                    newSticker(
                        artworkUri = "file:///install/media/cat.webp",
                        maskUri = "file:///install/media/cat-mask.png",
                        sourceUri = "file:///install/media/cat.jpg",
                    ),
                )

            assertEquals("logdate-media://library/cat.webp", created.artwork.uri)
            assertEquals("logdate-media://library/cat-mask.png", created.maskUri)
            assertEquals("logdate-media://library/cat.jpg", (created.source as StickerSource.Cutout).mediaRef)
            assertEquals(listOf(created), repository(library).observeStickers().first())
        }

    @Test
    fun `discarding a failed save removes its files and records them for reclamation first`() =
        runTest {
            val events = mutableListOf<String>()
            val tracking =
                object : InMemoryMediaManager() {
                    override suspend fun deleteOwnedMedia(uri: String): Boolean {
                        events += "deleted $uri"
                        return super.deleteOwnedMedia(uri)
                    }
                }
            val repository =
                OfflineFirstStickerRepository(
                    database.stickerDao(),
                    tracking,
                    StoredMediaReferences.Unchanged,
                    mediaReclamation = MediaReclamationJournal { events += "recorded $it" },
                )

            repository.discardUnsavedFiles(listOf("file:///stickers/cat.webp", "file:///stickers/cat.webp"))

            assertEquals(listOf("recorded file:///stickers/cat.webp", "deleted file:///stickers/cat.webp"), events)
        }

    @Test
    fun `discarding a failed save keeps files a saved sticker uses under any spelling`() =
        runTest {
            repository(library).createSticker(newSticker(artworkUri = "file:///install/media/cat.webp"))

            repository(library).discardUnsavedFiles(listOf("file:///install/media/cat.webp", "logdate-media://library/cat.webp"))

            assertTrue(media.deletedOwnedMediaUris.isEmpty())
        }

    @Test
    fun `replacing the source photo changes nothing else about the sticker`() =
        runTest {
            val created = repository().createSticker(newSticker())
            val stored = checkNotNull(database.stickerDao().getSticker(created.id)).copy(styleJson = NEWER_STYLE_JSON, label = "Cat")
            database.stickerDao().upsert(stored)
            currentTime += 5.minutes

            val moved = checkNotNull(repository().replaceSourceMedia(created.id, "file:///media/cat-copy.jpg"))

            assertEquals("file:///media/cat-copy.jpg", (moved.source as StickerSource.Cutout).mediaRef)
            val row = checkNotNull(database.stickerDao().getSticker(created.id))
            assertEquals(
                stored.copy(sourceJson = row.sourceJson, sourceMediaRef = "file:///media/cat-copy.jpg", updatedAt = currentTime),
                row,
            )
            assertTrue("file:///media/cat-copy.jpg" in database.stickerDao().mediaReferences())
        }

    @Test
    fun `replacing the source photo of a missing sticker returns null`() =
        runTest {
            assertNull(repository().replaceSourceMedia(Uuid.random(), "file:///media/cat-copy.jpg"))
        }

    private fun repository(references: StoredMediaReferences = StoredMediaReferences.Unchanged) =
        OfflineFirstStickerRepository(database.stickerDao(), media, references, clock = clock)

    private fun newSticker(
        artworkUri: String = "file:///stickers/${Uuid.random()}.webp",
        maskUri: String? = "file:///stickers/${Uuid.random()}-mask.webp",
        sourceUri: String = "file:///media/cat.jpg",
    ) = NewSticker(
        kind = StickerKind.CUTOUT,
        artwork = StickerArtwork(uri = artworkUri, sha256 = "9f2c", width = 640, height = 480),
        maskUri = maskUri,
        source = StickerSource.Cutout(mediaRef = sourceUri, engine = "mlkit-subject-segmentation"),
        sourceCapturedAt = null,
        sourcePlace = null,
    )

    private companion object {
        /** A style a newer app wrote, with a field this version has never heard of. */
        const val NEWER_STYLE_JSON = """{"version":2,"shape":"circle","tilt":2.0,"sparkle":{"density":0.3}}"""

        val library =
            StoredMediaReferences { reference ->
                if (reference.startsWith("file:///install/media/")) {
                    "logdate-media://library/" + reference.removePrefix("file:///install/media/")
                } else {
                    reference
                }
            }
    }
}
