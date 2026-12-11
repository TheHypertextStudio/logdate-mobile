package app.logdate.client.database.entities.sync

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One small sync bookkeeping value, such as where a photo was uploaded or when an upload may retry.
 *
 * These records grow with the library, so they live here instead of the shared preferences file,
 * which DataStore copies and rewrites in full on every edit.
 */
@Entity(tableName = "sync_records")
data class SyncRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "record_key")
    val key: String,
    @ColumnInfo(name = "record_value")
    val value: String,
)
