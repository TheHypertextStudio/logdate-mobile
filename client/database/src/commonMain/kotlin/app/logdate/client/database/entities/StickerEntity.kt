package app.logdate.client.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Room row for one of the person's stickers.
 *
 * [kind] is the `StickerKind` name. [sourceJson] and [styleJson] hold the serialized source and style.
 * The source moment is also copied into [sourceMediaRef], [sourceNoteId], [sourceCapturedAt],
 * [sourcePlaceId] and [sourcePlaceName] so stickers can be filtered without parsing JSON or
 * reading the note tables. [artworkUri], [maskUri] and [sourceMediaRef] are the files this sticker uses;
 * anything that deletes a stored file must check them first.
 */
@Entity(
    tableName = "stickers",
    indices = [
        Index("created_at"),
        Index("source_note_id"),
        Index("source_captured_at"),
        Index("source_place_id"),
        Index("source_media_ref"),
    ],
)
data class StickerEntity(
    @PrimaryKey
    val id: Uuid,
    val kind: String,
    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String,
    @ColumnInfo(name = "artwork_sha256")
    val artworkSha256: String,
    @ColumnInfo(name = "artwork_width")
    val artworkWidth: Int,
    @ColumnInfo(name = "artwork_height")
    val artworkHeight: Int,
    @ColumnInfo(name = "mask_uri")
    val maskUri: String?,
    @ColumnInfo(name = "source_json")
    val sourceJson: String,
    @ColumnInfo(name = "source_media_ref")
    val sourceMediaRef: String?,
    @ColumnInfo(name = "source_note_id")
    val sourceNoteId: Uuid?,
    @ColumnInfo(name = "source_captured_at")
    val sourceCapturedAt: Instant?,
    @ColumnInfo(name = "source_place_id")
    val sourcePlaceId: Uuid?,
    @ColumnInfo(name = "source_place_name")
    val sourcePlaceName: String?,
    val favorite: Boolean,
    @ColumnInfo(name = "style_json")
    val styleJson: String,
    @ColumnInfo(name = "style_version")
    val styleVersion: Int,
    val label: String?,
    val description: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Instant,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Instant,
    @ColumnInfo(name = "sync_version")
    val syncVersion: Long,
)
