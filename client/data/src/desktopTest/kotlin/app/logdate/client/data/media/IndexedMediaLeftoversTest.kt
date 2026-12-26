package app.logdate.client.data.media

import androidx.room.Room
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.entities.AudioNoteEntity
import app.logdate.client.database.entities.ImageNoteEntity
import app.logdate.client.database.entities.VideoNoteEntity
import app.logdate.client.database.getRoomDatabase
import app.logdate.client.media.storage.StoredMediaReferences
import app.logdate.client.media.storage.UnavailableMediaReferences
import app.logdate.client.sync.RoomSyncTransactionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** What counts as a leftover is erased for good, so most of these are about what must not count. */
class IndexedMediaLeftoversTest {
    private lateinit var file: Path
    private lateinit var database: LogDateDatabase
    private lateinit var library: OfflineIndexedMediaRepository
    private lateinit var leftovers: IndexedMediaLeftovers
    private val taken = Instant.parse("2026-01-02T03:04:05.678Z")

    @BeforeTest
    fun setup() {
        file = Files.createTempFile("logdate-leftovers-", ".db")
        database = getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(file.toString()))
        library = OfflineIndexedMediaRepository(database.indexedMediaDao(), database.mediaExifDao())
        leftovers =
            IndexedMediaLeftovers(
                imageNoteDao = database.imageNoteDao(),
                videoNoteDao = database.videoNoteDao(),
                audioNoteDao = database.audioNoteDao(),
                indexedMediaDao = database.indexedMediaDao(),
                mediaReferences = StoredMediaReferences { it.replace(OLD_FOLDER, "logdate-media://library/") },
                transactions = RoomSyncTransactionManager(database),
            )
    }

    @AfterTest
    fun tearDown() {
        database.close()
        Files.deleteIfExists(file)
    }

    @Test
    fun `a photo and a video whose entries are gone are leftovers`() =
        runTest {
            library.indexImage(BEACH, taken)
            library.indexVideo(WAVES, taken, 3.seconds)
            library.indexImage(LAKE, taken)
            photoEntry(LAKE)

            assertEquals(setOf(BEACH, WAVES), leftovers.find())
        }

    @Test
    fun `media any entry holds is not a leftover, however its place is written`() =
        runTest {
            library.indexImage(OLD_FOLDER + "beach.jpg", taken)
            photoEntry(BEACH, taken + 1.hours)
            library.indexVideo(WAVES, taken, 3.seconds)
            videoEntry(WAVES, taken + 1.hours)
            library.indexImage(LAKE, taken)
            voiceEntry(LAKE, taken + 1.hours)

            assertEquals(emptySet(), leftovers.find())
        }

    @Test
    fun `an entry still waiting for its photo after a restore holds it`() =
        runTest {
            library.indexImage(BEACH, taken)
            photoEntry(UnavailableMediaReferences.nativeRestore(BEACH), taken + 1.hours)

            assertEquals(emptySet(), leftovers.find())
        }

    @Test
    fun `the old file of an entry whose photo was replaced is not a leftover`() =
        runTest {
            library.indexImage(BEACH, taken)
            photoEntry(LAKE)

            assertEquals(emptySet(), leftovers.find())
        }

    @Test
    fun `a gallery photo and a recording are never leftovers`() =
        runTest {
            library.indexImage("content://media/external/images/media/7", taken)
            library.indexImage("file:///storage/emulated/0/DCIM/beach.jpg", taken)
            library.indexImage("logdate-media://recordings/recording_1.m4a", taken)

            assertEquals(emptySet(), leftovers.find())
        }

    @Test
    fun `removing takes only leftovers out of the Library`() =
        runTest {
            library.indexImage(OLD_FOLDER + "beach.jpg", taken)
            library.indexVideo(WAVES, taken, 3.seconds)
            library.indexImage(LAKE, taken)
            photoEntry(LAKE)

            leftovers.remove(setOf(BEACH, LAKE))

            assertEquals(setOf(WAVES, LAKE), library.observeAllMedia().first().mapTo(mutableSetOf()) { it.uri })
        }

    private suspend fun photoEntry(
        reference: String,
        created: Instant = taken,
    ) = database.imageNoteDao().addNote(ImageNoteEntity(contentUri = reference, lastUpdated = created, created = created))

    private suspend fun videoEntry(
        reference: String,
        created: Instant,
    ) = database.videoNoteDao().addNote(VideoNoteEntity(contentUri = reference, lastUpdated = created, created = created))

    private suspend fun voiceEntry(
        reference: String,
        created: Instant,
    ) = database.audioNoteDao().addNote(AudioNoteEntity(contentUri = reference, lastUpdated = created, created = created))

    private companion object {
        const val OLD_FOLDER = "file:///data/user/0/studio.hypertext.logdate/files/media/"
        const val BEACH = "logdate-media://library/beach.jpg"
        const val LAKE = "logdate-media://library/lake.jpg"
        const val WAVES = "logdate-media://library/waves.mp4"
    }
}
