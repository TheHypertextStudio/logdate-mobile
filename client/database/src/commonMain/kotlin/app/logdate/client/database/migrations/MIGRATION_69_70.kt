@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Adds indexes used by Places day views, place pickers, and device activity carry-in lookups.
 *
 * - `places(deleted_at, last_updated)` avoids sorting all places when listing active ones.
 * - `user_places(name)` avoids sorting saved places when reading the catalog for a day view.
 * - `user_places(latitude, longitude)` bounds nearby-place queries without scanning every row.
 * - `location_activity(device_id, timestamp, recorded_at)` seeks straight to a device's newest event.
 * - `history_records(ownerId, origin, recordType, deleted, observedAt)` covers calendar day-summary
 *   observation timestamp reads without visiting the table or non-observation rows.
 */
val MIGRATION_69_70 =
    object : Migration(69, 70) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_places_deleted_at_last_updated` " +
                    "ON `places` (`deleted_at`, `last_updated`)",
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_user_places_name` " +
                    "ON `user_places` (`name`)",
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_user_places_latitude_longitude` " +
                    "ON `user_places` (`latitude`, `longitude`)",
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_location_activity_device_id_timestamp_recorded_at` " +
                    "ON `location_activity` (`device_id`, `timestamp`, `recorded_at`)",
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_history_records_ownerId_origin_recordType_deleted_observedAt` " +
                    "ON `history_records` (`ownerId`, `origin`, `recordType`, `deleted`, `observedAt`)",
            )
        }
    }
