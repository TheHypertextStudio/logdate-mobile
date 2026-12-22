package app.logdate.client.database

import androidx.room.Room
import androidx.room.execSQL
import androidx.room.testing.MigrationTestHelper
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.entities.StickerEntity
import app.logdate.client.database.migrations.MIGRATION_65_66
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Validates migration 66, which changes three indexes, and the search index an updated journal ends up with. */
class Migration65To66JvmTest {
    private val databaseFile = Files.createTempFile("logdate-migration-65-66", ".db")

    private val helper =
        MigrationTestHelper(
            Path.of("schemas"),
            databaseFile,
            BundledSQLiteDriver(),
            LogDateDatabase::class,
            { LogDateDatabaseConstructor.initialize() },
            emptyList(),
        )

    @AfterTest
    fun tearDown() {
        Files.deleteIfExists(databaseFile)
        Files.deleteIfExists(databaseFile.resolveSibling("${databaseFile.fileName}-wal"))
        Files.deleteIfExists(databaseFile.resolveSibling("${databaseFile.fileName}-shm"))
    }

    @Test
    fun `recorded activity is kept and lookups read the matching index`() {
        helper.createDatabase(65).use { connection ->
            connection.execSQL(
                "INSERT INTO location_activity (id, user_id, device_id, timestamp, recorded_at, activity_type, transition_type) " +
                    "VALUES ('walk', 'user', 'phone', 1000, 1001, 'WALKING', 'ENTER')",
            )
        }

        helper.runMigrationsAndValidate(66, listOf(MIGRATION_65_66)).use { connection ->
            val latest =
                "FROM location_activity WHERE user_id = 'user' AND device_id = 'phone' AND timestamp < 2000 " +
                    "ORDER BY timestamp DESC, id DESC LIMIT 1"
            assertEquals(listOf("walk"), connection.queryText("SELECT id $latest"))
            val plan = connection.queryText("EXPLAIN QUERY PLAN SELECT * $latest", column = 3).joinToString()
            assertTrue("index_location_activity_user_id_device_id_timestamp_id" in plan, plan)
            assertTrue("TEMP B-TREE" !in plan, plan)

            val linked =
                connection
                    .queryText(
                        "EXPLAIN QUERY PLAN SELECT * FROM person_links " +
                            "WHERE target_type = 'NOTE' AND target_id = 'walk' AND status = 'ACTIVE'",
                        column = 3,
                    ).joinToString()
            assertTrue("index_person_links_target_type_target_id" in linked, linked)
        }
    }

    @Test
    fun `stickers saved before the update stay searchable and follow later changes`() =
        runTest {
            val kept = Uuid.random()
            helper.createDatabase(65).use { connection ->
                connection.createOldSearchIndex()
                connection.execSQL(
                    "INSERT INTO stickers (id, source_photo_uri, image_uri, created_at, label) " +
                        "VALUES ('$kept', 'photo.jpg', 'kept.png', 1000, 'heron')",
                )
            }

            val database = getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(databaseFile.absolutePathString()))
            try {
                val search = database.searchDao()
                val added = sticker(label = "otter")
                database.stickerDao().upsert(added)
                assertEquals(listOf(added.id.toString()), search.searchRanked("otter*", limit = 10).map { it.uid })

                assertTrue(search.rebuildIfNeeded())
                assertEquals(listOf(kept.toString()), search.searchRanked("heron*", limit = 10).map { it.uid })
                assertEquals(1, search.searchRanked("otter*", limit = 10).size)

                database.useWriterConnection { connection ->
                    connection.execSQL("UPDATE stickers SET label = 'pelican' WHERE id = '$kept'")
                }
                assertTrue(search.searchRanked("heron*", limit = 10).isEmpty())
                assertEquals(listOf(kept.toString()), search.searchRanked("pelican*", limit = 10).map { it.uid })

                database.useWriterConnection { connection -> connection.execSQL("DELETE FROM stickers WHERE id = '$kept'") }
                assertTrue(search.searchRanked("pelican*", limit = 10).isEmpty())
            } finally {
                database.close()
            }
        }

    /** The search index and sticker triggers as version 65 of the app left them on a phone. */
    private fun SQLiteConnection.createOldSearchIndex() {
        execSQL(
            "CREATE TABLE search_index_metadata (id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1), " +
                "schemaVersion INTEGER NOT NULL, generation INTEGER NOT NULL DEFAULT 0, lastRebuiltAt INTEGER NOT NULL)",
        )
        execSQL("INSERT INTO search_index_metadata (id, schemaVersion, generation, lastRebuiltAt) VALUES (1, 5, 1, 0)")
        execSQL(
            "CREATE VIRTUAL TABLE entries_fts USING fts5(" +
                "uid UNINDEXED, content, created UNINDEXED, contentType UNINDEXED, tokenize = 'porter unicode61')",
        )
        execSQL(
            "CREATE TRIGGER stickers_fts_insert AFTER INSERT ON stickers WHEN NEW.label IS NOT NULL BEGIN " +
                "INSERT INTO entries_fts(uid, content, created, contentType) " +
                "VALUES (NEW.id, NEW.label, NEW.created_at, 'sticker'); END",
        )
        execSQL(
            "CREATE TRIGGER stickers_fts_update AFTER UPDATE ON stickers BEGIN " +
                "DELETE FROM entries_fts WHERE uid = OLD.id AND contentType = 'sticker'; " +
                "INSERT INTO entries_fts(uid, content, created, contentType) " +
                "SELECT NEW.id, NEW.label, NEW.created_at, 'sticker' WHERE NEW.label IS NOT NULL; END",
        )
        execSQL(
            "CREATE TRIGGER stickers_fts_delete AFTER DELETE ON stickers BEGIN " +
                "DELETE FROM entries_fts WHERE uid = OLD.id AND contentType = 'sticker'; END",
        )
    }

    private fun sticker(label: String) =
        StickerEntity(
            id = Uuid.random(),
            kind = "CUTOUT",
            artworkUri = "sticker.png",
            artworkSha256 = "",
            artworkWidth = 0,
            artworkHeight = 0,
            maskUri = null,
            sourceJson = "{}",
            sourceMediaRef = "photo.jpg",
            sourceNoteId = null,
            sourceCapturedAt = null,
            sourcePlaceId = null,
            sourcePlaceName = null,
            favorite = false,
            styleJson = "{}",
            styleVersion = 1,
            label = label,
            description = null,
            createdAt = Instant.fromEpochMilliseconds(2_000),
            updatedAt = Instant.fromEpochMilliseconds(2_000),
            syncVersion = 0,
        )

    private fun SQLiteConnection.queryText(
        sql: String,
        column: Int = 0,
    ): List<String> =
        prepare(sql).use { row ->
            buildList { while (row.step()) add(row.getText(column)) }
        }
}
