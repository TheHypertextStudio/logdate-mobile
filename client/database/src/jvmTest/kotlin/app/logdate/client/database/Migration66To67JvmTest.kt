package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_66_67
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class Migration66To67JvmTest {
    @Test
    fun `migration 66 to 67 keeps photos and videos and starts them without a description`() {
        val file = Files.createTempFile("media-description-migration-66-67", ".db")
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
            helper.createDatabase(66).use { connection ->
                for (table in MEDIA_TABLES) {
                    connection.execSQL(
                        "INSERT INTO $table (contentUri,uid,lastUpdated,created,syncVersion) VALUES ('old.file','$table-old',2000,1000,0)",
                    )
                }
            }
            helper.runMigrationsAndValidate(67, listOf(MIGRATION_66_67)).use { connection ->
                for (table in MEDIA_TABLES) {
                    connection.execSQL(
                        "INSERT INTO $table (contentUri,uid,lastUpdated,created,syncVersion,alt_text) " +
                            "VALUES ('new.file','$table-new',2000,1000,0,'Two people on a pier')",
                    )
                    val descriptions =
                        connection.prepare("SELECT contentUri, alt_text FROM $table ORDER BY uid").use { row ->
                            buildList { while (row.step()) add(row.getText(0) to row.getText(1)) }
                        }
                    assertEquals(listOf("new.file" to "Two people on a pier", "old.file" to ""), descriptions)
                }
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private companion object {
        val MEDIA_TABLES = listOf("image_notes", "video_notes")
    }
}
