@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Lets each video be framed or edge to edge, like a photo. Existing videos stay edge to edge. A table
 * that already has the column is left as it is, as in [MIGRATION_54_55].
 */
val MIGRATION_64_65 =
    object : Migration(64, 65) {
        override fun migrate(connection: SQLiteConnection) {
            if (connection.hasColumn("video_notes", "presentation")) return
            connection.execSQL("ALTER TABLE video_notes ADD COLUMN presentation TEXT NOT NULL DEFAULT 'EdgeToEdge'")
        }
    }
