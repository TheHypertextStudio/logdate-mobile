@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Gives each photo and video a place for a description that is read aloud to people who can't see it.
 * Existing ones start without one. A table that already has the column is left as it is, as in
 * [MIGRATION_54_55].
 */
val MIGRATION_66_67 =
    object : Migration(66, 67) {
        override fun migrate(connection: SQLiteConnection) {
            for (table in listOf("image_notes", "video_notes")) {
                if (connection.hasColumn(table, "alt_text")) continue
                connection.execSQL("ALTER TABLE $table ADD COLUMN alt_text TEXT NOT NULL DEFAULT ''")
            }
        }
    }
