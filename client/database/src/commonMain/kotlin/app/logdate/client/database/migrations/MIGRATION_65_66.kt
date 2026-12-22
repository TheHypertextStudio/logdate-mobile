@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Indexes the last recorded activity before a moment and the watch deliveries that are due, so each
 * lookup reads only the rows it returns however long the history grows.
 *
 * Nearly every link to a person has the same status. SQLite could still pick the index on it over the
 * one for the person or the entry, and then read every link, so that index is dropped.
 */
val MIGRATION_65_66 =
    object : Migration(65, 66) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_location_activity_user_id_device_id_timestamp_id` " +
                    "ON `location_activity` (`user_id`, `device_id`, `timestamp`, `id`)",
            )
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_peer_delivery_peerScope_direction_nextAttemptAt` " +
                    "ON `peer_delivery` (`peerScope`, `direction`, `nextAttemptAt`)",
            )
            connection.execSQL("DROP INDEX IF EXISTS `index_person_links_status`")
        }
    }
