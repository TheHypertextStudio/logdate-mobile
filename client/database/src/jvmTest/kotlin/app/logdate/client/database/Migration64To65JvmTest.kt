package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_64_65
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Migration64To65JvmTest {
    @Test
    fun `migration 64 to 65 keeps existing videos edge to edge and lets new ones be framed`() {
        val file = Files.createTempFile("video-presentation-migration-64-65", ".db")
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
            helper.createDatabase(64).use { connection ->
                connection.execSQL(
                    "INSERT INTO video_notes (contentUri,durationMs,uid,lastUpdated,created,syncVersion) " +
                        "VALUES ('clip.mp4',4000,'v-old',2000,1000,0)",
                )
            }
            helper.runMigrationsAndValidate(65, listOf(MIGRATION_64_65)).use { connection ->
                connection.prepare("SELECT presentation FROM video_notes WHERE uid = 'v-old'").use { row ->
                    assertTrue(row.step())
                    assertEquals("EdgeToEdge", row.getText(0))
                }
                connection.execSQL(
                    "INSERT INTO video_notes (contentUri,uid,lastUpdated,created,syncVersion,presentation) " +
                        "VALUES ('new.mp4','v-new',2000,1000,0,'Framed')",
                )
                connection.prepare("SELECT presentation FROM video_notes WHERE uid = 'v-new'").use { row ->
                    assertTrue(row.step())
                    assertEquals("Framed", row.getText(0))
                }
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
