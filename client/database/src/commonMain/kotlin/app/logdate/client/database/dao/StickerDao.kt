package app.logdate.client.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.logdate.client.database.entities.StickerEntity
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

@Dao
interface StickerDao {
    /** Every sticker, newest first. */
    @Query("SELECT * FROM stickers ORDER BY created_at DESC")
    fun observeStickers(): Flow<List<StickerEntity>>

    @Query("SELECT * FROM stickers WHERE id = :id")
    suspend fun getSticker(id: Uuid): StickerEntity?

    /** Inserts [sticker], or updates the stored row that has its id. */
    @Upsert
    suspend fun upsert(sticker: StickerEntity)

    /**
     * Every file a sticker uses as its artwork, mask or source photo.
     *
     * Media is stored content-addressed, so a sticker can share a file with an entry or another sticker.
     */
    @Query(
        "SELECT artwork_uri FROM stickers UNION SELECT mask_uri FROM stickers WHERE mask_uri IS NOT NULL " +
            "UNION SELECT source_media_ref FROM stickers WHERE source_media_ref IS NOT NULL",
    )
    suspend fun mediaReferences(): List<String>
}
