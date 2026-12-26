package app.logdate.client.data.notes

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.logdate.client.data.fakes.FakeJournalRepository
import app.logdate.client.data.fakes.FakeSyncMetadataService
import app.logdate.client.data.media.OfflineIndexedMediaRepository
import app.logdate.client.data.restore.findMediaNamesInDatabase
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.entities.PostcardEntity
import app.logdate.client.database.entities.people.PersonEntity
import app.logdate.client.database.entities.sync.SyncRecordEntity
import app.logdate.client.database.getRoomDatabase
import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaObject
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.sync.RoomSyncTransactionManager
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Android erases a deleted entry's file a day later, unless a search of the whole database finds
 * something that still uses it. These run the deletion and that search on a real database.
 */
class DeletedPhotoFileTest {
    private lateinit var file: Path
    private lateinit var database: LogDateDatabase
    private lateinit var notes: OfflineFirstJournalNotesRepository
    private val released = mutableListOf<String>()
    private val taken = Instant.parse("2026-01-02T03:04:05Z")

    @BeforeTest
    fun setup() {
        file = Files.createTempFile("logdate-deleted-file-", ".db")
        database = getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(file.toString()))
        notes =
            OfflineFirstJournalNotesRepository(
                textNoteDao = database.textNoteDao(),
                imageNoteDao = database.imageNoteDao(),
                audioNoteDao = database.audioNoteDao(),
                videoNoteDao = database.videoNoteDao(),
                journalContentDao = database.journalContentDao(),
                journalRepository = FakeJournalRepository(),
                mediaCaptionDao = database.mediaCaptionDao(),
                indexedMediaRepository = OfflineIndexedMediaRepository(database.indexedMediaDao(), database.mediaExifDao()),
                mediaManager = ReadablePhotos(),
                transactionManager = RoomSyncTransactionManager(database),
                syncMetadataService = FakeSyncMetadataService(),
                mediaReclamation = MediaReclamationJournal { released += it },
            )
    }

    @AfterTest
    fun tearDown() {
        database.close()
        Files.deleteIfExists(file)
    }

    @Test
    fun `nothing uses a photo once its entry is deleted, though sync still has a record of it`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)
            database.syncRecordDao().put(SyncRecordEntity("sync_media_ref_${photo.uid}", """{"localUri":"$BEACH"}"""))
            assertEquals(setOf(BEACH_NAME), stillUsed())

            notes.removeById(photo.uid)

            assertEquals(listOf(BEACH), released)
            assertEquals(emptySet(), stillUsed())
        }

    @Test
    fun `a carousel keeps the photos on its slides and behind them`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)
            database.postcardDao().insert(carousel("""{"slides":[{"elements":[{"mediaUri":"$BEACH"}]}]}"""))
            database.postcardDao().insert(carousel("""{"background":{"mediaUri":"$LAKE"}}"""))

            notes.removeById(photo.uid)

            assertEquals(setOf(BEACH_NAME, LAKE_NAME), stillUsed())
        }

    @Test
    fun `a person's photo and another entry keep a file`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)
            notes.create(photo(LAKE))
            database.personDao().insert(
                PersonEntity(id = Uuid.random(), name = "Dad", photoUri = BEACH, origin = "manual", created = taken, lastUpdated = taken),
            )

            notes.removeById(photo.uid)

            assertEquals(setOf(BEACH_NAME, LAKE_NAME), stillUsed())
        }

    @Test
    fun `a deletion from another device releases the file, and an edit does not`() =
        runTest {
            val photo = photo(BEACH)
            notes.create(photo)

            notes.deleteFromSync(photo.uid)
            notes.createFromSync(photo.copy(caption = "At the beach"))
            assertEquals(emptyList(), released)

            notes.applyDeletionFromSync(photo.uid)
            assertEquals(listOf(BEACH), released)
        }

    @Test
    fun `a gallery photo is never released`() =
        runTest {
            val linked = photo("content://media/external/images/media/7")
            notes.create(linked)

            notes.removeById(linked.uid)

            assertEquals(emptyList(), released)
        }

    private fun stillUsed(): Set<String> =
        BundledSQLiteDriver().open(file.toString()).use { connection ->
            findMediaNamesInDatabase(setOf(BEACH_NAME, LAKE_NAME, "0000.jpg")) { sql, arguments ->
                connection.prepare(sql).use { statement ->
                    arguments.forEachIndexed { index, value -> statement.bindText(index + 1, value) }
                    buildList {
                        while (statement.step()) {
                            add(List(statement.getColumnCount()) { if (statement.isNull(it)) null else statement.getText(it) })
                        }
                    }
                }
            }
        }

    private fun photo(mediaRef: String) = JournalNote.Image(creationTimestamp = taken, lastUpdated = taken, mediaRef = mediaRef)

    private fun carousel(document: String) =
        PostcardEntity(id = Uuid.random(), title = "Summer", createdAt = taken, modifiedAt = taken, documentJson = document)

    private class ReadablePhotos : InMemoryMediaManager() {
        override suspend fun getMedia(uri: String): MediaObject =
            MediaObject.Image(name = "photo", uri = uri, size = 1, timestamp = Instant.parse("2026-01-02T03:04:05Z"))
    }

    private companion object {
        val BEACH_NAME = "a1".repeat(32) + ".jpg"
        val LAKE_NAME = "b2".repeat(32) + ".jpg"
        val BEACH = "logdate-media://library/objects/sha256/a1/$BEACH_NAME"
        val LAKE = "logdate-media://library/objects/sha256/b2/$LAKE_NAME"
    }
}
