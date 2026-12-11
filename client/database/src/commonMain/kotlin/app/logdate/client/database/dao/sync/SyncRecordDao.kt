package app.logdate.client.database.dao.sync

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.logdate.client.database.entities.sync.SyncRecordEntity
import kotlinx.coroutines.flow.Flow

/** Reads and writes [SyncRecordEntity] rows; multi-key changes commit together or not at all. */
@Dao
abstract class SyncRecordDao {
    @Query("SELECT record_value FROM sync_records WHERE record_key = :key")
    abstract suspend fun get(key: String): String?

    @Query("SELECT * FROM sync_records WHERE record_key IN (:keys)")
    protected abstract suspend fun getBatch(keys: List<String>): List<SyncRecordEntity>

    @Query("SELECT record_value FROM sync_records WHERE record_key = :key")
    abstract fun observe(key: String): Flow<String?>

    @Upsert
    abstract suspend fun put(record: SyncRecordEntity)

    @Upsert
    protected abstract suspend fun putAll(records: List<SyncRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertMissing(records: List<SyncRecordEntity>)

    @Query("DELETE FROM sync_records WHERE record_key = :key")
    abstract suspend fun delete(key: String)

    @Query("DELETE FROM sync_records WHERE record_key IN (:keys)")
    protected abstract suspend fun deleteBatch(keys: List<String>)

    @Query("DELETE FROM sync_records")
    abstract suspend fun clear()

    /** Values for [keys] from one consistent read. */
    @Transaction
    open suspend fun getAll(keys: Set<String>): Map<String, String> =
        keys.chunked(MAX_BOUND_KEYS).flatMap { getBatch(it) }.associate { it.key to it.value }

    /** Writes every value and removes every key mapped to null, as one change. */
    @Transaction
    open suspend fun apply(values: Map<String, String?>) {
        val (removed, written) = values.entries.partition { it.value == null }
        removed.map { it.key }.chunked(MAX_BOUND_KEYS).forEach { deleteBatch(it) }
        putAll(written.map { SyncRecordEntity(it.key, it.value!!) })
    }

    /** Applies [values] only when every key in [expected] still holds the expected value. */
    @Transaction
    open suspend fun compareAndSet(
        expected: Map<String, String?>,
        values: Map<String, String?>,
    ): Boolean {
        val current = getAll(expected.keys)
        if (expected.any { (key, value) -> current[key] != value }) return false
        apply(values)
        return true
    }

    /**
     * Copies [records] in once, keyed by [marker]. Rows already present win, and a second call
     * after the marker exists changes nothing, so an interrupted import can safely run again.
     */
    @Transaction
    open suspend fun importOnce(
        marker: String,
        records: Map<String, String>,
    ): Boolean {
        if (get(marker) != null) return false
        records.entries.chunked(MAX_BOUND_KEYS).forEach { chunk ->
            insertMissing(chunk.map { SyncRecordEntity(it.key, it.value) })
        }
        put(SyncRecordEntity(marker, "1"))
        return true
    }

    private companion object {
        /** Stays under SQLite's oldest bound-argument limit of 999. */
        const val MAX_BOUND_KEYS = 500
    }
}
