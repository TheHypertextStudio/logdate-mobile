@file:Suppress("ktlint:standard:filename")

package app.logdate.client.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL

/**
 * Rebuilds `stickers` so a sticker can be more than a cut-out of a photo.
 *
 * SQLite cannot drop the NOT NULL from `source_photo_uri` in place, so the rows are copied into a new
 * table, the old table is dropped and the new one renamed. Existing rows become cut-outs that keep
 * their photo, note, name and creation time and take the default style; the capture time and place
 * come from the source note when it still exists. Their artwork was never measured, so its checksum is
 * empty and its size 0 by 0.
 *
 * Dropping the table also drops its search triggers. SearchIndexBootstrapper puts back any trigger
 * that is missing when the database opens, before anything can write to it.
 *
 * A `stickers` table that already has the `kind` column was rebuilt by an earlier run and is left as it
 * is, because a database reopened with a lowered version marker (as the journal merge persistence test
 * does) runs this migration again.
 */
val MIGRATION_68_69 =
    object : Migration(68, 69) {
        override fun migrate(connection: SQLiteConnection) {
            if (connection.hasColumn("stickers", "kind")) return

            connection.execSQL(createStickersTable)
            readLegacyStickers(connection).forEach { sticker -> insertSticker(connection, sticker) }
            connection.execSQL("DROP TABLE `stickers`")
            connection.execSQL("ALTER TABLE `stickers_new` RENAME TO `stickers`")
            stickerIndexes.forEach(connection::execSQL)
        }
    }

private const val LEGACY_ENGINE = "mlkit-subject-segmentation"

private const val DEFAULT_STYLE_JSON =
    """{"version":1,"shape":"die_cut","outlineColor":"#FFFFFF","outlineWidth":0.04,"fillColor":null,""" +
        """"shadow":true,"tilt":-4.0,"finish":"none","label":null}"""

private val createStickersTable =
    """
    CREATE TABLE IF NOT EXISTS `stickers_new` (
        `id` TEXT NOT NULL,
        `kind` TEXT NOT NULL,
        `artwork_uri` TEXT NOT NULL,
        `artwork_sha256` TEXT NOT NULL,
        `artwork_width` INTEGER NOT NULL,
        `artwork_height` INTEGER NOT NULL,
        `mask_uri` TEXT,
        `source_json` TEXT NOT NULL,
        `source_media_ref` TEXT,
        `source_note_id` TEXT,
        `source_captured_at` INTEGER,
        `source_place_id` TEXT,
        `source_place_name` TEXT,
        `favorite` INTEGER NOT NULL,
        `style_json` TEXT NOT NULL,
        `style_version` INTEGER NOT NULL,
        `label` TEXT,
        `description` TEXT,
        `created_at` INTEGER NOT NULL,
        `updated_at` INTEGER NOT NULL,
        `sync_version` INTEGER NOT NULL,
        PRIMARY KEY(`id`)
    )
    """.trimIndent()

private val selectLegacyStickers =
    """
    SELECT s.id, s.source_photo_uri, s.source_moment_ref, s.image_uri, s.created_at, s.label,
           COALESCE(i.created, v.created),
           COALESCE(i.place_id, v.place_id),
           p.name
    FROM stickers s
    LEFT JOIN image_notes i ON i.uid = s.source_moment_ref
    LEFT JOIN video_notes v ON v.uid = s.source_moment_ref
    LEFT JOIN places p ON p.id = COALESCE(i.place_id, v.place_id)
    """.trimIndent()

private val insertStickerSql =
    """
    INSERT INTO `stickers_new` (
        id, kind, artwork_uri, artwork_sha256, artwork_width, artwork_height, mask_uri,
        source_json, source_media_ref, source_note_id, source_captured_at, source_place_id, source_place_name,
        favorite, style_json, style_version, label, description, created_at, updated_at, sync_version
    ) VALUES (?, 'CUTOUT', ?, '', 0, 0, NULL, ?, ?, ?, ?, ?, ?, 0, ?, 1, ?, NULL, ?, ?, 0)
    """.trimIndent()

private val stickerIndexes =
    listOf(
        "CREATE INDEX IF NOT EXISTS `index_stickers_created_at` ON `stickers` (`created_at`)",
        "CREATE INDEX IF NOT EXISTS `index_stickers_source_note_id` ON `stickers` (`source_note_id`)",
        "CREATE INDEX IF NOT EXISTS `index_stickers_source_captured_at` ON `stickers` (`source_captured_at`)",
        "CREATE INDEX IF NOT EXISTS `index_stickers_source_place_id` ON `stickers` (`source_place_id`)",
        "CREATE INDEX IF NOT EXISTS `index_stickers_source_media_ref` ON `stickers` (`source_media_ref`)",
    )

private class LegacySticker(
    val id: String,
    val sourcePhotoUri: String,
    val sourceMomentRef: String?,
    val imageUri: String,
    val createdAt: Long,
    val label: String?,
    val capturedAt: Long?,
    val placeId: String?,
    val placeName: String?,
)

private fun readLegacyStickers(connection: SQLiteConnection): List<LegacySticker> =
    connection.prepare(selectLegacyStickers).use { row ->
        buildList {
            while (row.step()) {
                add(
                    LegacySticker(
                        id = row.getText(0),
                        sourcePhotoUri = row.getText(1),
                        sourceMomentRef = row.textOrNull(2),
                        imageUri = row.getText(3),
                        createdAt = row.getLong(4),
                        label = row.textOrNull(5),
                        capturedAt = if (row.isNull(6)) null else row.getLong(6),
                        placeId = row.textOrNull(7),
                        placeName = row.textOrNull(8),
                    ),
                )
            }
        }
    }

private fun insertSticker(
    connection: SQLiteConnection,
    sticker: LegacySticker,
) {
    connection.prepare(insertStickerSql).use { statement ->
        statement.bindText(1, sticker.id)
        statement.bindText(2, sticker.imageUri)
        statement.bindText(3, legacySourceJson(sticker.sourcePhotoUri, sticker.sourceMomentRef))
        statement.bindText(4, sticker.sourcePhotoUri)
        statement.bindTextOrNull(5, sticker.sourceMomentRef)
        statement.bindLongOrNull(6, sticker.capturedAt)
        statement.bindTextOrNull(7, sticker.placeId)
        statement.bindTextOrNull(8, sticker.placeName)
        statement.bindText(9, DEFAULT_STYLE_JSON)
        statement.bindTextOrNull(10, sticker.label)
        statement.bindLong(11, sticker.createdAt)
        statement.bindLong(12, sticker.createdAt)
        statement.step()
    }
}

/** `StickerSource.Cutout` as `StickerStyle.json` encodes it; the database module has no serializer. */
private fun legacySourceJson(
    mediaRef: String,
    noteId: String?,
): String =
    buildString {
        append("{\"type\":\"cutout\",\"mediaRef\":")
        appendJsonString(mediaRef)
        append(",\"noteId\":")
        if (noteId == null) append("null") else appendJsonString(noteId)
        append(",\"frameMs\":null,\"engine\":\"$LEGACY_ENGINE\"}")
    }

private fun StringBuilder.appendJsonString(value: String) {
    append('"')
    for (char in value) {
        when {
            char == '"' -> append("\\\"")
            char == '\\' -> append("\\\\")
            char < ' ' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
            else -> append(char)
        }
    }
    append('"')
}

private fun SQLiteStatement.textOrNull(index: Int): String? = if (isNull(index)) null else getText(index)

private fun SQLiteStatement.bindTextOrNull(
    index: Int,
    value: String?,
) {
    if (value == null) bindNull(index) else bindText(index, value)
}

private fun SQLiteStatement.bindLongOrNull(
    index: Int,
    value: Long?,
) {
    if (value == null) bindNull(index) else bindLong(index, value)
}
