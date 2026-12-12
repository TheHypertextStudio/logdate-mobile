package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_63_64
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Migration63To64JvmTest {
    @Test
    fun `migration 63 to 64 keeps existing places and adds the sync records table`() {
        val file = Files.createTempFile("sync-records-migration-63-64", ".db")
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
            helper.createDatabase(63).use { connection ->
                connection.execSQL(
                    "INSERT INTO user_places (id,name,latitude,longitude,radius_meters,description,created_at,updated_at,category) " +
                        "VALUES ('p-old','Cafe',37.77,-122.41,75.0,NULL,1000,2000,NULL)",
                )
            }
            helper.runMigrationsAndValidate(64, listOf(MIGRATION_63_64)).use { connection ->
                connection.prepare("SELECT id FROM user_places").use { row ->
                    assertTrue(row.step())
                    assertEquals("p-old", row.getText(0))
                }
                connection
                    .execSQL("INSERT INTO sync_records (record_key,record_value) VALUES ('sync_media_ref_a','ref')")
                connection.prepare("SELECT record_value FROM sync_records WHERE record_key = 'sync_media_ref_a'").use {
                    row ->
                    assertTrue(row.step())
                    assertEquals("ref", row.getText(0))
                }
            }
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
