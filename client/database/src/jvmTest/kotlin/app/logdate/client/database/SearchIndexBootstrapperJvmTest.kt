package app.logdate.client.database

import androidx.room.Room
import androidx.room.execSQL
import androidx.room.useWriterConnection
import app.logdate.client.database.entities.AudioNoteEntity
import app.logdate.client.database.entities.AudioTagEntity
import app.logdate.client.database.entities.PlaceEntity
import app.logdate.client.database.entities.TextNoteEntity
import app.logdate.client.database.entities.TranscriptionEntity
import app.logdate.client.database.entities.TranscriptionStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.io.path.absolutePathString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Unit tests for the search indexing logic on the JVM.
 *
 * These tests verify that journal entries, transcriptions, and ambient sound
 * tags are correctly indexed in the database for full-text search (FTS),
 * and that indexed content is properly updated when the source data changes.
 */
class SearchIndexBootstrapperJvmTest {
    private var database: LogDateDatabase? = null
    private var databasePath = Files.createTempFile("logdate-search-index", ".db")

    @AfterTest
    fun tearDown() {
        database?.close()
        database = null

        Files.deleteIfExists(databasePath)
        Files.deleteIfExists(databasePath.resolveSibling("${databasePath.fileName}-wal"))
        Files.deleteIfExists(databasePath.resolveSibling("${databasePath.fileName}-shm"))
    }

    @Test
    fun `fresh database indexes inserted text notes`() =
        runTest {
            val database = openDatabase()
            val note =
                TextNoteEntity(
                    content = "Hiked the sunrise trail before breakfast.",
                    uid = Uuid.random(),
                    created = Instant.fromEpochMilliseconds(1_000),
                    lastUpdated = Instant.fromEpochMilliseconds(1_000),
                )

            database.textNoteDao().addNote(note)

            val results = database.searchDao().searchRanked("hik*", limit = 10)

            assertEquals(1, results.size)
            assertEquals(note.uid.toString(), results.single().uid)
            assertTrue(database.searchDao().observeGeneration().first() ?: 0L > 0L)
        }

    @Test
    fun `transcription search uses source audio note date and deletes with source note`() =
        runTest {
            val database = openDatabase()
            val audioNote =
                AudioNoteEntity(
                    contentUri = "memo.m4a",
                    uid = Uuid.random(),
                    created = Instant.fromEpochMilliseconds(10_000),
                    lastUpdated = Instant.fromEpochMilliseconds(10_000),
                )
            val transcription =
                TranscriptionEntity(
                    id = Uuid.random(),
                    noteId = audioNote.uid,
                    text = "Adventures on the coastal trail",
                    status = TranscriptionStatus.COMPLETED,
                    created = Instant.fromEpochMilliseconds(20_000),
                    lastUpdated = Instant.fromEpochMilliseconds(25_000),
                )

            database.audioNoteDao().addNote(audioNote)
            database.transcriptionDao().insertTranscription(transcription)

            val initialResults = database.searchDao().searchRanked("advent*", limit = 10)

            assertEquals(1, initialResults.size)
            assertEquals(audioNote.created.toEpochMilliseconds(), initialResults.single().created)

            database.audioNoteDao().removeNote(audioNote.uid)

            val afterDelete = database.searchDao().searchRanked("advent*", limit = 10)
            assertTrue(afterDelete.isEmpty())
        }

    @Test
    fun `ambient sound tags are searchable and cascade with the parent audio note`() =
        runTest {
            val database = openDatabase()
            val audioNote =
                AudioNoteEntity(
                    contentUri = "rainwalk.m4a",
                    uid = Uuid.random(),
                    created = Instant.fromEpochMilliseconds(30_000),
                    lastUpdated = Instant.fromEpochMilliseconds(30_000),
                )
            val rainTag =
                AudioTagEntity(
                    id = Uuid.random(),
                    noteId = audioNote.uid,
                    soundName = "Rain",
                    confidence = 0.92f,
                    startMs = 0L,
                    durationMs = 12_000L,
                    created = Instant.fromEpochMilliseconds(31_000),
                )
            val birdsTag =
                AudioTagEntity(
                    id = Uuid.random(),
                    noteId = audioNote.uid,
                    soundName = "Bird",
                    confidence = 0.71f,
                    startMs = 4_000L,
                    durationMs = 6_000L,
                    created = Instant.fromEpochMilliseconds(31_500),
                )

            database.audioNoteDao().addNote(audioNote)
            database.audioTagDao().insertTags(listOf(rainTag, birdsTag))

            val rainResults = database.searchDao().searchRanked("rain", limit = 10)
            assertEquals(1, rainResults.size)
            assertEquals(audioNote.uid.toString(), rainResults.single().uid)
            assertEquals("ambient_sound", rainResults.single().contentType)

            val birdResults = database.searchDao().searchRanked("bird", limit = 10)
            assertEquals(1, birdResults.size)
            assertEquals(audioNote.uid.toString(), birdResults.single().uid)

            database.audioNoteDao().removeNote(audioNote.uid)

            assertTrue(database.searchDao().searchRanked("rain", limit = 10).isEmpty())
            assertTrue(database.searchDao().searchRanked("bird", limit = 10).isEmpty())
        }

    @Test
    fun `opening a database with an outdated index leaves the rebuild to a later call`() =
        runTest {
            val first = openDatabase()
            val note =
                TextNoteEntity(
                    content = "Watched the herons at the marsh.",
                    uid = Uuid.random(),
                    created = Instant.fromEpochMilliseconds(1_000),
                    lastUpdated = Instant.fromEpochMilliseconds(1_000),
                )
            first.textNoteDao().addNote(note)
            first.useWriterConnection { connection ->
                connection.execSQL("DELETE FROM search_documents")
                connection.execSQL("UPDATE search_index_metadata SET schemaVersion = 4 WHERE id = 1")
            }
            first.close()
            database = null

            val search = reopenDatabase().searchDao()

            assertTrue(search.searchRanked("heron*", limit = 10).isEmpty(), "the database rebuilt the index while opening")
            assertTrue(search.rebuildIfNeeded())
            val found = search.searchRanked("heron*", limit = 10)
            assertEquals(listOf(note.uid.toString()), found.map { it.uid })
            assertFalse(search.rebuildIfNeeded(), "a current index was rebuilt again")
        }

    @Test
    fun `unbounded searches return at most the requested number of matches`() =
        runTest {
            val database = openDatabase()
            repeat(30) { index ->
                database.textNoteDao().addNote(
                    TextNoteEntity(
                        content = "Lake swim number $index",
                        uid = Uuid.random(),
                        created = Instant.fromEpochMilliseconds(1_000L + index),
                        lastUpdated = Instant.fromEpochMilliseconds(1_000L + index),
                    ),
                )
            }

            assertEquals(12, database.searchDao().search("lake*", limit = 12).size)
            assertEquals(12, database.searchDao().searchWithSnippets("lake*", limit = 12).size)
        }

    @Test
    fun `an index in the old form is replaced and keeps following edits`() =
        runTest {
            val first = openDatabase()
            val note = textNote("Watched the herons at the marsh.")
            first.textNoteDao().addNote(note)
            first.useWriterConnection { connection ->
                connection.execSQL("DROP TABLE entries_fts_vocab")
                connection.execSQL("DROP TABLE entries_fts")
                connection.execSQL("DROP TABLE search_documents")
                connection.execSQL("DROP TRIGGER text_notes_fts_content_update")
                connection.execSQL(
                    "CREATE VIRTUAL TABLE entries_fts USING fts5(" +
                        "uid UNINDEXED, content, created UNINDEXED, contentType UNINDEXED, tokenize = 'porter unicode61')",
                )
                connection.execSQL(
                    "CREATE TRIGGER text_notes_fts_content_update AFTER UPDATE ON text_notes BEGIN " +
                        "DELETE FROM entries_fts WHERE uid = OLD.uid; END",
                )
                connection.execSQL("UPDATE search_index_metadata SET schemaVersion = 5 WHERE id = 1")
            }
            first.close()
            database = null

            val reopened = reopenDatabase()
            assertTrue(reopened.searchDao().rebuildIfNeeded())
            assertEquals(1, reopened.searchDao().searchRanked("heron*", limit = 10).size)

            reopened.textNoteDao().updateForRestore(note.copy(content = "Watched the otters at the river."))

            assertTrue(reopened.searchDao().searchRanked("heron*", limit = 10).isEmpty())
            assertEquals(1, reopened.searchDao().searchRanked("otter*", limit = 10).size)
        }

    @Test
    fun `a trigger recreated in an older form is replaced when the database opens`() =
        runTest {
            val first = openDatabase()
            first.useWriterConnection { connection ->
                connection.execSQL("DROP TRIGGER stickers_fts_delete")
                connection.execSQL(
                    "CREATE TRIGGER stickers_fts_delete AFTER DELETE ON stickers BEGIN " +
                        "DELETE FROM entries_fts WHERE uid = OLD.id; END",
                )
            }
            first.close()
            database = null

            val definition = reopenDatabase().queryText("SELECT sql FROM sqlite_master WHERE name = 'stickers_fts_delete'").single()

            assertTrue("DELETE FROM search_documents" in definition, definition)
        }

    @Test
    fun `saving a note without changing its words leaves the index alone`() =
        runTest {
            val database = openDatabase()
            val note = textNote("Hiked the sunrise trail.")
            database.textNoteDao().addNote(note)
            val indexed = database.searchDao().getGeneration()

            database.textNoteDao().updateForRestore(note.copy(lastUpdated = Instant.fromEpochMilliseconds(9_000)))
            assertEquals(indexed, database.searchDao().getGeneration())

            database.textNoteDao().updateForRestore(note.copy(content = "Swam in the lake."))
            assertEquals(indexed?.plus(1), database.searchDao().getGeneration())
        }

    @Test
    fun `saving a place again keeps one search result for it`() =
        runTest {
            val database = openDatabase()
            val place =
                PlaceEntity(
                    id = Uuid.random(),
                    name = "Heron marsh",
                    latitude = 36.0,
                    longitude = -115.0,
                    created = Instant.fromEpochMilliseconds(1_000),
                    lastUpdated = Instant.fromEpochMilliseconds(1_000),
                )

            repeat(2) { database.placeDao().insert(place) }

            assertEquals(1, database.searchDao().searchRanked("heron*", limit = 10).size)
        }

    @Test
    fun `triggers find the rows they replace through an index`() =
        runTest {
            val database = openDatabase()
            val removals =
                database
                    .queryText("SELECT sql FROM sqlite_master WHERE type = 'trigger'")
                    .flatMap { trigger -> Regex("DELETE FROM search_documents[^;]*").findAll(trigger).map { it.value } }
                    .map { statement -> statement.replace(Regex("(OLD|NEW)\\.\\w+"), "'value'") }
                    .distinct()
            assertTrue(removals.isNotEmpty())

            removals.forEach { statement ->
                val plan = database.queryText("EXPLAIN QUERY PLAN $statement", column = 3).joinToString()
                assertTrue("SEARCH search_documents USING" in plan, "$statement: $plan")
            }
        }

    @Test
    fun `notes can be saved and found after everything is erased`() =
        runTest {
            val database = openDatabase()
            database.textNoteDao().addNote(textNote("Watched the herons at the marsh."))

            database.clearAllLogDateTables()
            val note = textNote("Watched the otters at the river.")
            database.textNoteDao().addNote(note)

            assertTrue(database.searchDao().searchRanked("heron*", limit = 10).isEmpty())
            assertEquals(listOf(note.uid.toString()), database.searchDao().searchRanked("otter*", limit = 10).map { it.uid })
        }

    private fun textNote(content: String) =
        TextNoteEntity(
            content = content,
            uid = Uuid.random(),
            created = Instant.fromEpochMilliseconds(1_000),
            lastUpdated = Instant.fromEpochMilliseconds(1_000),
        )

    private suspend fun LogDateDatabase.queryText(
        sql: String,
        column: Int = 0,
    ): List<String> =
        useWriterConnection { connection ->
            connection.usePrepared(sql) { statement ->
                buildList { while (statement.step()) add(statement.getText(column)) }
            }
        }

    private fun openDatabase(): LogDateDatabase {
        database?.close()
        Files.deleteIfExists(databasePath)
        databasePath = Files.createTempFile("logdate-search-index", ".db")
        Files.deleteIfExists(databasePath)

        return reopenDatabase()
    }

    private fun reopenDatabase(): LogDateDatabase =
        getRoomDatabase(
            builder = Room.databaseBuilder<LogDateDatabase>(databasePath.absolutePathString()),
        ).also { database = it }
}
