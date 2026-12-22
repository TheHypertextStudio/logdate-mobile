package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_67_68
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runs the 67 to 68 stickers rebuild through Room's own schema validation on the exported schemas, and
 * checks that existing stickers survive, named stickers stay searchable and a second run changes nothing.
 * It needs no device.
 */
class StickerTableMigrationJvmTest {
    private val databaseFile = Files.createTempFile("logdate-migration", ".db")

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
    }

    @Test
    fun `existing stickers become cutouts that keep their photo note name and time`() {
        helper.createDatabase(67).use { connection ->
            connection.execSQL(
                "INSERT INTO places (id, name, latitude, longitude, radius, units, created, last_updated, sync_version) " +
                    "VALUES ('$PLACE_ID', 'Ocean Beach', 37.76, -122.51, 50.0, 'METERS', 1, 1, 0)",
            )
            connection.execSQL(
                "INSERT INTO image_notes (uid, contentUri, lastUpdated, created, syncVersion, place_id) " +
                    "VALUES ('$NOTE_ID', 'file:///media/cat.jpg', 1710000000000, 1700000000000, 0, '$PLACE_ID')",
            )
            connection.execSQL(
                "INSERT INTO stickers (id, source_photo_uri, source_moment_ref, image_uri, created_at, label) " +
                    "VALUES ('$STICKER_ID', 'file:///media/cat.jpg', '$NOTE_ID', 'file:///stickers/cat.png', 1710000000000, 'Cat')",
            )
            connection.execSQL(
                "INSERT INTO stickers (id, source_photo_uri, source_moment_ref, image_uri, created_at, label) " +
                    "VALUES ('$SECOND_STICKER_ID', 'file:///media/say \"cheese\".jpg', NULL, 'file:///stickers/cheese.png', " +
                    "1710000000001, NULL)",
            )
        }

        helper.runMigrationsAndValidate(68, listOf(MIGRATION_67_68)).use { connection ->
            connection
                .prepare(
                    "SELECT kind, artwork_uri, artwork_sha256, artwork_width, artwork_height, mask_uri, source_json, " +
                        "source_media_ref, source_note_id, source_captured_at, source_place_id, source_place_name, " +
                        "favorite, style_json, style_version, label, description, created_at, updated_at, sync_version " +
                        "FROM stickers WHERE id = '$STICKER_ID'",
                ).use { row ->
                    assertTrue(row.step(), "the sticker is gone after the migration")
                    assertEquals("CUTOUT", row.getText(0))
                    assertEquals("file:///stickers/cat.png", row.getText(1))
                    assertEquals("", row.getText(2))
                    assertEquals(0L, row.getLong(3))
                    assertEquals(0L, row.getLong(4))
                    assertTrue(row.isNull(5), "an old sticker has no mask")
                    assertEquals(
                        """{"type":"cutout","mediaRef":"file:///media/cat.jpg","noteId":"$NOTE_ID","frameMs":null,""" +
                            """"engine":"mlkit-subject-segmentation"}""",
                        row.getText(6),
                    )
                    assertEquals("file:///media/cat.jpg", row.getText(7))
                    assertEquals(NOTE_ID, row.getText(8))
                    assertEquals(1_700_000_000_000L, row.getLong(9))
                    assertEquals(PLACE_ID, row.getText(10))
                    assertEquals("Ocean Beach", row.getText(11))
                    assertEquals(0L, row.getLong(12))
                    assertEquals(DEFAULT_STYLE_JSON, row.getText(13))
                    assertEquals(1L, row.getLong(14))
                    assertEquals("Cat", row.getText(15))
                    assertTrue(row.isNull(16))
                    assertEquals(1_710_000_000_000L, row.getLong(17))
                    assertEquals(1_710_000_000_000L, row.getLong(18))
                    assertEquals(0L, row.getLong(19))
                }

            connection
                .prepare(
                    "SELECT source_json, source_note_id, source_captured_at, source_place_id FROM stickers " +
                        "WHERE id = '$SECOND_STICKER_ID'",
                ).use { row ->
                    assertTrue(row.step(), "a sticker without a note is gone after the migration")
                    assertEquals(
                        """{"type":"cutout","mediaRef":"file:///media/say \"cheese\".jpg","noteId":null,"frameMs":null,""" +
                            """"engine":"mlkit-subject-segmentation"}""",
                        row.getText(0),
                    )
                    assertTrue(row.isNull(1))
                    assertTrue(row.isNull(2))
                    assertTrue(row.isNull(3))
                }
        }
    }

    @Test
    fun `named stickers stay searchable after the rebuild`() {
        helper.createDatabase(67).use { connection ->
            SearchIndexBootstrapper.bootstrap(connection)
            connection.execSQL(
                "INSERT INTO stickers (id, source_photo_uri, source_moment_ref, image_uri, created_at, label) " +
                    "VALUES ('$STICKER_ID', 'file:///media/cat.jpg', NULL, 'file:///stickers/cat.png', 1710000000000, 'Sleepy cat')",
            )
        }

        helper.runMigrationsAndValidate(68, listOf(MIGRATION_67_68)).use { connection ->
            SearchIndexBootstrapper.bootstrap(connection)
            assertEquals(bootstrappedStickerTriggers(), stickerTriggers(connection))
            assertEquals(listOf("Sleepy cat"), indexedStickerText(connection, STICKER_ID))

            val generationBefore = searchGeneration(connection)
            connection.execSQL("UPDATE stickers SET label = 'Grumpy cat' WHERE id = '$STICKER_ID'")
            assertEquals(listOf("Grumpy cat"), indexedStickerText(connection, STICKER_ID))
            assertTrue(searchGeneration(connection) > generationBefore, "renaming a sticker must refresh search results")

            connection.execSQL(newStickerInsert(SECOND_STICKER_ID, "Beach dog"))
            assertEquals(listOf("Beach dog"), indexedStickerText(connection, SECOND_STICKER_ID))

            connection.execSQL("DELETE FROM stickers WHERE id = '$STICKER_ID'")
            assertEquals(emptyList(), indexedStickerText(connection, STICKER_ID))
        }
    }

    @Test
    fun `running the rebuild again leaves an already rebuilt table alone`() {
        helper.createDatabase(67).use { connection ->
            SearchIndexBootstrapper.bootstrap(connection)
        }

        helper.runMigrationsAndValidate(68, listOf(MIGRATION_67_68)).use { connection ->
            SearchIndexBootstrapper.bootstrap(connection)
            connection.execSQL(newStickerInsert(SECOND_STICKER_ID, "Beach dog"))

            MIGRATION_67_68.migrate(connection)

            connection.prepare("SELECT kind, label FROM stickers WHERE id = '$SECOND_STICKER_ID'").use { row ->
                assertTrue(row.step(), "a second run removed a sticker")
                assertEquals("CUTOUT", row.getText(0))
                assertEquals("Beach dog", row.getText(1))
            }
            assertEquals(bootstrappedStickerTriggers(), stickerTriggers(connection))
            assertEquals(listOf("Beach dog"), indexedStickerText(connection, SECOND_STICKER_ID))
        }
    }

    /** The sticker triggers a new database gets, so a migrated one is held to the same definitions. */
    private fun bootstrappedStickerTriggers(): Set<String> =
        searchIndexContextTriggers.filterTo(mutableSetOf()) { it.startsWith("CREATE TRIGGER stickers_") }

    private fun stickerTriggers(connection: SQLiteConnection): Set<String> =
        connection
            .prepare("SELECT sql FROM sqlite_master WHERE type = 'trigger' AND tbl_name = 'stickers'")
            .use { row ->
                buildSet {
                    while (row.step()) add(row.getText(0))
                }
            }

    private fun indexedStickerText(
        connection: SQLiteConnection,
        id: String,
    ): List<String> =
        connection
            .prepare("SELECT content FROM search_documents WHERE uid = '$id' AND contentType = 'sticker'")
            .use { row ->
                buildList {
                    while (row.step()) add(row.getText(0))
                }
            }

    private fun searchGeneration(connection: SQLiteConnection): Long =
        connection.prepare("SELECT generation FROM search_index_metadata WHERE id = 1").use { row ->
            assertTrue(row.step())
            row.getLong(0)
        }

    private fun newStickerInsert(
        id: String,
        label: String,
    ): String =
        "INSERT INTO stickers (id, kind, artwork_uri, artwork_sha256, artwork_width, artwork_height, source_json, " +
            "favorite, style_json, style_version, label, created_at, updated_at, sync_version) " +
            "VALUES ('$id', 'CUTOUT', 'file:///stickers/$id.webp', '', 0, 0, '{}', 0, '{}', 1, '$label', " +
            "1720000000000, 1720000000000, 0)"

    private companion object {
        const val STICKER_ID = "0b7e4c9a-2f3d-4e5a-8b6c-7d8e9f0a1b2c"
        const val SECOND_STICKER_ID = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a"
        const val NOTE_ID = "6f1c2a1e-8a59-4c1b-9a8e-1d2f3a4b5c6d"
        const val PLACE_ID = "3c9d8e7f-6a5b-4c3d-9e2f-1a0b9c8d7e6f"
        const val DEFAULT_STYLE_JSON =
            """{"version":1,"shape":"die_cut","outlineColor":"#FFFFFF","outlineWidth":0.04,"fillColor":null,""" +
                """"shadow":true,"tilt":-4.0,"finish":"none","label":null}"""
    }
}
