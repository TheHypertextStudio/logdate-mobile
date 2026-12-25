package app.logdate.client.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.logdate.client.database.migrations.MIGRATION_69_70
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Validates migration 70, which indexes Places and location-history day lookups without changing rows. */
class Migration69To70JvmTest {
    private val databaseFile = Files.createTempFile("logdate-migration-69-70", ".db")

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
    fun `places and location-history rows are kept and day queries use their indexes`() {
        helper.createDatabase(69).use { connection ->
            connection.execSQL(
                "INSERT INTO places (id, name, latitude, longitude, radius, units, created, last_updated, sync_version, deleted_at) " +
                    "VALUES ('p-old', 'Bakery', 36.1, -115.1, 100.0, 'm', 1000, 1000, 1, NULL)",
            )
            connection.execSQL(
                "INSERT INTO places (id, name, latitude, longitude, radius, units, created, last_updated, sync_version, deleted_at) " +
                    "VALUES ('p-new', 'Library', 36.2, -115.2, 100.0, 'm', 2000, 2000, 2, NULL)",
            )
            connection.execSQL(
                "INSERT INTO places (id, name, latitude, longitude, radius, units, created, last_updated, sync_version, deleted_at) " +
                    "VALUES ('p-gone', 'Old Cafe', 36.3, -115.3, 100.0, 'm', 3000, 3000, 3, 3500)",
            )
            connection.execSQL(
                "INSERT INTO user_places (id, name, latitude, longitude, radius_meters, description, created_at, updated_at, category) " +
                    "VALUES ('up-b', 'Park', 36.20, -115.20, 120.0, NULL, 1000, 1000, 'outdoors')",
            )
            connection.execSQL(
                "INSERT INTO user_places (id, name, latitude, longitude, radius_meters, description, created_at, updated_at, category) " +
                    "VALUES ('up-a', 'Home', 36.10, -115.10, 80.0, NULL, 1000, 1000, 'home')",
            )
            connection.execSQL(
                "INSERT INTO user_places (id, name, latitude, longitude, radius_meters, description, created_at, updated_at, category) " +
                    "VALUES ('up-c', 'Far', 40.00, -120.00, 80.0, NULL, 1000, 1000, NULL)",
            )
            connection.execSQL(
                "INSERT INTO location_activity (id, user_id, device_id, timestamp, recorded_at, activity_type, transition_type) " +
                    "VALUES ('a-d1-old', 'u1', 'd1', 1000, 1001, 'STILL', 'ENTER')",
            )
            connection.execSQL(
                "INSERT INTO location_activity (id, user_id, device_id, timestamp, recorded_at, activity_type, transition_type) " +
                    "VALUES ('a-d1-new', 'u1', 'd1', 2000, 2005, 'WALKING', 'ENTER')",
            )
            connection.execSQL(
                "INSERT INTO location_activity (id, user_id, device_id, timestamp, recorded_at, activity_type, transition_type) " +
                    "VALUES ('a-d2-newer', 'u2', 'd2', 3000, 3001, 'IN_VEHICLE', 'ENTER')",
            )
            val insertHistoryRecord =
                "INSERT INTO history_records " +
                    "(ownerId, origin, id, recordType, payload, deviceId, deviceVersion, serverVersion, deleted, dirty, observedAt) "
            connection.execSQL(
                insertHistoryRecord + "VALUES ('u1', 'o1', 'obs-1', 'observation', '{}', 'd1', 1, 1, 0, 0, 1500)",
            )
            connection.execSQL(
                insertHistoryRecord + "VALUES ('u1', 'o1', 'obs-del', 'observation', NULL, 'd1', 1, 2, 1, 0, 1600)",
            )
            connection.execSQL(
                insertHistoryRecord + "VALUES ('u1', 'o1', 'place-1', 'place', '{}', 'd1', 1, 1, 0, 0, 1700)",
            )
        }

        helper.runMigrationsAndValidate(70, listOf(MIGRATION_69_70)).use { connection ->
            val activePlacesQuery = "SELECT id FROM places WHERE deleted_at IS NULL ORDER BY last_updated DESC"
            assertEquals(listOf("p-new", "p-old"), connection.queryText(activePlacesQuery))
            val activePlacesPlan = connection.queryPlan("SELECT * FROM places WHERE deleted_at IS NULL ORDER BY last_updated DESC")
            assertTrue("index_places_deleted_at_last_updated" in activePlacesPlan, activePlacesPlan)
            assertTrue("TEMP B-TREE" !in activePlacesPlan, activePlacesPlan)

            val allUserPlacesQuery = "SELECT id FROM user_places ORDER BY name ASC"
            assertEquals(listOf("up-c", "up-a", "up-b"), connection.queryText(allUserPlacesQuery))
            val allUserPlacesPlan = connection.queryPlan("SELECT * FROM user_places ORDER BY name ASC")
            assertTrue("index_user_places_name" in allUserPlacesPlan, allUserPlacesPlan)
            assertTrue("TEMP B-TREE" !in allUserPlacesPlan, allUserPlacesPlan)

            val bboxQuery =
                "SELECT id FROM user_places WHERE latitude BETWEEN 36.05 AND 36.25 " +
                    "AND longitude BETWEEN -115.25 AND -115.05 ORDER BY name ASC"
            assertEquals(listOf("up-a", "up-b"), connection.queryText(bboxQuery))
            val bboxPlan =
                connection.queryPlan(
                    "SELECT * FROM user_places WHERE latitude BETWEEN 36.05 AND 36.25 " +
                        "AND longitude BETWEEN -115.25 AND -115.05 ORDER BY name ASC",
                )
            assertTrue("index_user_places_latitude_longitude" in bboxPlan, bboxPlan)

            val latestActivityQuery =
                "SELECT id FROM location_activity WHERE device_id = 'd1' AND timestamp >= 500 " +
                    "ORDER BY timestamp DESC, recorded_at DESC LIMIT 1"
            assertEquals(listOf("a-d1-new"), connection.queryText(latestActivityQuery))
            val latestActivityPlan =
                connection.queryPlan(
                    "SELECT * FROM location_activity WHERE device_id = 'd1' AND timestamp >= 500 " +
                        "ORDER BY timestamp DESC, recorded_at DESC LIMIT 1",
                )
            assertTrue("index_location_activity_device_id_timestamp_recorded_at" in latestActivityPlan, latestActivityPlan)
            assertTrue("TEMP B-TREE" !in latestActivityPlan, latestActivityPlan)

            val obsTimestampsQuery =
                "SELECT observedAt FROM history_records WHERE ownerId = 'u1' AND origin = 'o1' " +
                    "AND recordType = 'observation' AND deleted = 0 AND observedAt IS NOT NULL " +
                    "AND observedAt >= 1000 AND observedAt < 2000"
            assertEquals(listOf("1500"), connection.queryText(obsTimestampsQuery))
            val obsTimestampsPlan = connection.queryPlan(obsTimestampsQuery)
            assertTrue(
                "COVERING INDEX index_history_records_ownerId_origin_recordType_deleted_observedAt" in obsTimestampsPlan,
                obsTimestampsPlan,
            )

            // Migration uses IF NOT EXISTS so re-running it on a migrated database is a no-op.
            MIGRATION_69_70.migrate(connection)
            assertEquals(listOf("p-new", "p-old"), connection.queryText(activePlacesQuery))
        }
    }

    private fun SQLiteConnection.queryText(sql: String): List<String> =
        prepare(sql).use { row ->
            buildList { while (row.step()) add(row.getText(0)) }
        }

    private fun SQLiteConnection.queryPlan(sql: String): String =
        prepare("EXPLAIN QUERY PLAN $sql").use { row ->
            buildString { while (row.step()) appendLine(row.getText(3)) }
        }
}
