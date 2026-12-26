package app.logdate.client.data.notes

import androidx.room.Room
import app.logdate.client.data.fakes.FakeJournalRepository
import app.logdate.client.data.fakes.FakeSyncMetadataService
import app.logdate.client.data.media.OfflineIndexedMediaRepository
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.getRoomDatabase
import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaObject
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.sync.RoomSyncTransactionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The Library shows whatever is indexed. A photo leaves it when the last entry holding it is
 * deleted, here or on another device, and stays through everything that is not a deletion.
 */
class DeletedPhotoLibraryTest {
    private lateinit var file: Path
    private lateinit var database: LogDateDatabase
    private lateinit var library: OfflineIndexedMediaRepository
    private lateinit var notes: OfflineFirstJournalNotesRepository
    private val taken = Instant.parse("2026-01-02T03:04:05Z")

    @BeforeTest
    fun setup() {
        file = Files.createTempFile("logdate-deleted-photo-", ".db")
        database = getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(file.toString()))
        library = OfflineIndexedMediaRepository(database.indexedMediaDao(), database.mediaExifDao())
        notes =
            OfflineFirstJournalNotesRepository(
                textNoteDao = database.textNoteDao(),
                imageNoteDao = database.imageNoteDao(),
                audioNoteDao = database.audioNoteDao(),
                videoNoteDao = database.videoNoteDao(),
                journalContentDao = database.journalContentDao(),
                journalRepository = FakeJournalRepository(),
                mediaCaptionDao = database.mediaCaptionDao(),
                indexedMediaRepository = library,
                mediaManager = ReadableMedia(),
                transactionManager = RoomSyncTransactionManager(database),
                syncMetadataService = FakeSyncMetadataService(),
            )
    }

    @AfterTest
    fun tearDown() {
        database.close()
        Files.deleteIfExists(file)
    }

    @Test
    fun `deleting an entry takes its photo or video out of the Library and leaves the rest`() =
        runTest {
            val photo = photo(BEACH)
            val video = JournalNote.Video(creationTimestamp = taken, lastUpdated = taken, mediaRef = WAVES)
            notes.create(photo)
            notes.create(video)
            notes.create(photo(LAKE))
            assertEquals(setOf(BEACH, WAVES, LAKE), inLibrary())

            notes.removeById(photo.uid)
            assertEquals(setOf(WAVES, LAKE), inLibrary())

            notes.remove(video)
            assertEquals(setOf(LAKE), inLibrary())
        }

    @Test
    fun `a photo two entries hold stays until both are deleted`() =
        runTest {
            val first = photo(BEACH)
            val second = photo(BEACH)
            notes.create(first)
            notes.create(second)

            notes.removeById(first.uid)
            assertEquals(setOf(BEACH), inLibrary())

            notes.removeById(second.uid)
            assertEquals(emptySet(), inLibrary())
        }

    @Test
    fun `deleting many entries in a row takes out each photo`() =
        runTest {
            val photos = List(100) { index -> photo("logdate-media://library/photo-$index.jpg") }
            photos.forEach { notes.create(it) }

            // Reading two tables at once on the transaction's connection crashed about one run in three.
            photos.forEach { notes.removeById(it.uid) }

            assertEquals(emptySet(), inLibrary())
        }

    @Test
    fun `a photo in the phone's gallery keeps its link`() =
        runTest {
            val linked = photo(GALLERY)
            notes.create(linked)

            notes.removeById(linked.uid)

            assertEquals(setOf(GALLERY), inLibrary())
        }

    @Test
    fun `a deletion from another device takes the photo out too`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)

            notes.applyDeletionFromSync(photo.uid)

            assertEquals(null, notes.getNoteById(photo.uid))
            assertEquals(emptySet(), inLibrary())
        }

    @Test
    fun `removing only this device's copy of an entry keeps its photo in the same place`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)
            val before = library.observeAllMedia().first()

            // How sync writes an edit made on another device: the old copy out, the new one in.
            notes.deleteFromSync(photo.uid)
            assertEquals(before, library.observeAllMedia().first())
            notes.createFromSync(photo.copy(caption = "At the beach"))

            assertEquals(before, library.observeAllMedia().first())
        }

    @Test
    fun `an entry that comes back brings its photo back`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)
            notes.removeById(photo.uid)
            assertEquals(emptySet(), inLibrary())

            notes.create(photo)

            assertEquals(setOf(BEACH), inLibrary())
        }

    private suspend fun inLibrary(): Set<String> = library.observeAllMedia().first().mapTo(mutableSetOf()) { it.uri }

    private fun photo(mediaRef: String) = JournalNote.Image(creationTimestamp = taken, lastUpdated = taken, mediaRef = mediaRef)

    /** Reads every file as what its name says it is. */
    private class ReadableMedia : InMemoryMediaManager() {
        override suspend fun getMedia(uri: String): MediaObject {
            val taken = Instant.parse("2026-01-02T03:04:05Z")
            return if (uri.endsWith(".mp4")) {
                MediaObject.Video(name = "video", uri = uri, size = 1, timestamp = taken, duration = 3.seconds)
            } else {
                MediaObject.Image(name = "photo", uri = uri, size = 1, timestamp = taken)
            }
        }
    }

    private companion object {
        const val BEACH = "logdate-media://library/beach.jpg"
        const val LAKE = "logdate-media://library/lake.jpg"
        const val WAVES = "logdate-media://library/waves.mp4"
        const val GALLERY = "content://media/external/images/media/7"
    }
}
