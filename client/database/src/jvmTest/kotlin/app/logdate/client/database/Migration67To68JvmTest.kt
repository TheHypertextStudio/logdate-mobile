package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_67_68
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class Migration67To68JvmTest {
    @Test
    fun `migration 67 to 68 keeps every note and finds handwriting with an index`() {
        val file = Files.createTempFile("handwriting-index-migration-67-68", ".db")
        val helper =
            MigrationTestHelper(
                Path.of("schemas"),
                file,
                BundledSQLiteDriver(),
                LogDateDatabase::class,
                { LogDateDatabaseConstructor.initialize() },
                emptyList(),
            )
        try {
            helper.createDatabase(67).use { connection ->
                listOf("typed" to "text", "older" to "handwriting", "newer" to "handwriting").forEachIndexed { index, (uid, format) ->
                    connection.execSQL(
                        "INSERT INTO text_notes (content,uid,lastUpdated,created,syncVersion,content_format) " +
                            "VALUES ('kept','$uid',2000,${1000 + index},0,'$format')",
                    )
                }
            }
            helper.runMigrationsAndValidate(68, listOf(MIGRATION_67_68)).use { connection ->
                val query = "SELECT uid FROM text_notes WHERE content_format = 'handwriting' ORDER BY created DESC"
                val pages =
                    connection.prepare(query).use { row ->
                        buildList { while (row.step()) add(row.getText(0)) }
                    }
                assertEquals(listOf("newer", "older"), pages)
                val plan =
                    connection.prepare("EXPLAIN QUERY PLAN $query").use { row ->
                        buildList { while (row.step()) add(row.getText(3)) }
                    }
                assertEquals(
                    listOf("SEARCH text_notes USING INDEX index_text_notes_content_format_created (content_format=?)"),
                    plan,
                )
                val kept = connection.prepare("SELECT COUNT(*) FROM text_notes").use { it.apply { step() }.getLong(0) }
                assertEquals(3, kept)
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
