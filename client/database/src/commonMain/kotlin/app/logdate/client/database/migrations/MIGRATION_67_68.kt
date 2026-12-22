@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Lets the Library find handwritten pages without reading every text note. */
val MIGRATION_67_68 =
    object : Migration(67, 68) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_text_notes_content_format_created` " +
                    "ON `text_notes` (`content_format`, `created`)",
            )
        }
    }
