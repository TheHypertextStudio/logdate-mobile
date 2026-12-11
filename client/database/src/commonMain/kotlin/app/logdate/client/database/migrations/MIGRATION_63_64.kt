@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Adds a table for sync bookkeeping that grows with the library, such as where each photo was
 * uploaded, so it no longer lives in the shared preferences file. The app copies existing values
 * from preferences on first use; this migration only creates the table.
 */
val MIGRATION_63_64 =
    object : Migration(63, 64) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE IF NOT EXISTS sync_records (" +
                    "record_key TEXT NOT NULL, record_value TEXT NOT NULL, PRIMARY KEY(record_key))",
            )
        }
    }
