package app.logdate.client.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import app.logdate.client.database.entities.LocationLogEntity
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

@Dao
interface LocationHistoryDao {
    @Query("SELECT * FROM location_logs WHERE sample_id = :sampleId LIMIT 1")
    suspend fun getBySampleId(sampleId: String): LocationLogEntity?

    @Query("SELECT * FROM location_logs ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLastLocation(): LocationLogEntity?

    @Query("SELECT * FROM location_logs ORDER BY timestamp DESC LIMIT 1")
    fun observeLastLocation(): Flow<LocationLogEntity?>

    @Query("SELECT * FROM location_logs ORDER BY timestamp DESC")
    suspend fun getAllLocationHistory(): List<LocationLogEntity>

    @Query("SELECT * FROM location_logs ORDER BY timestamp DESC")
    fun observeAllLocationHistory(): Flow<List<LocationLogEntity>>

    @Query("SELECT * FROM location_logs WHERE timestamp >= :startTime AND timestamp < :endTime ORDER BY timestamp DESC")
    fun observeLocationHistoryBetween(
        startTime: Instant,
        endTime: Instant,
    ): Flow<List<LocationLogEntity>>

    @Query("SELECT * FROM location_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentLocationHistory(limit: Int): List<LocationLogEntity>

    @Query("SELECT * FROM location_logs WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    suspend fun getLocationHistoryBetween(
        startTime: Instant,
        endTime: Instant,
    ): List<LocationLogEntity>

    @Query(
        "SELECT * FROM location_logs WHERE user_id = :userId AND device_id = :deviceId " +
            "AND (logged_at > :afterLoggedAt OR (logged_at = :afterLoggedAt AND sample_id > :afterSampleId)) " +
            "ORDER BY logged_at, sample_id LIMIT :limit",
    )
    suspend fun getPage(
        userId: String,
        deviceId: String,
        afterLoggedAt: Instant,
        afterSampleId: String,
        limit: Int,
    ): List<LocationLogEntity>

    @Query(
        "SELECT * FROM location_logs WHERE user_id = :userId AND device_id = :deviceId " +
            "AND (ingestion_seq > :afterSequence OR (ingestion_seq = :afterSequence AND sample_id > :afterSampleId)) " +
            "ORDER BY ingestion_seq, sample_id LIMIT :limit",
    )
    suspend fun getPageBySequence(
        userId: String,
        deviceId: String,
        afterSequence: Long,
        afterSampleId: String,
        limit: Int,
    ): List<LocationLogEntity>

    /**
     * The highest sequence number stored for any owner or device.
     *
     * Every new location asks for this. No index starts with `ingestion_seq`, so a plain `MAX` reads
     * the whole history. This steps through the owner and device pairs in the index and reads the
     * last entry of each.
     */
    @Query(
        """
        WITH RECURSIVE
            owners(user_id) AS (
                SELECT MIN(user_id) FROM location_logs
                UNION ALL
                SELECT (SELECT MIN(l.user_id) FROM location_logs l WHERE l.user_id > owners.user_id)
                FROM owners WHERE owners.user_id IS NOT NULL
            ),
            devices(user_id, device_id) AS (
                SELECT owners.user_id, (SELECT MIN(l.device_id) FROM location_logs l WHERE l.user_id = owners.user_id)
                FROM owners WHERE owners.user_id IS NOT NULL
                UNION ALL
                SELECT devices.user_id, (
                    SELECT MIN(l.device_id) FROM location_logs l
                    WHERE l.user_id = devices.user_id AND l.device_id > devices.device_id
                )
                FROM devices WHERE devices.device_id IS NOT NULL
            )
        SELECT COALESCE(MAX((
            SELECT MAX(l.ingestion_seq) FROM location_logs l
            WHERE l.user_id = devices.user_id AND l.device_id = devices.device_id
        )), 0)
        FROM devices WHERE devices.device_id IS NOT NULL
        """,
    )
    suspend fun maxIngestionSeq(): Long

    @Transaction
    suspend fun addLocationLogWithSequence(locationLog: LocationLogEntity): Long {
        val nextSeq = if (locationLog.ingestionSeq > 0L) locationLog.ingestionSeq else maxIngestionSeq() + 1L
        addLocationLog(locationLog.copy(ingestionSeq = nextSeq))
        return nextSeq
    }

    @Transaction
    suspend fun addLocationLogsWithSequence(locationLogs: List<LocationLogEntity>) {
        var nextSeq = maxIngestionSeq()
        addLocationLogs(
            locationLogs.map { log ->
                if (log.ingestionSeq > 0L) {
                    log
                } else {
                    nextSeq += 1L
                    log.copy(ingestionSeq = nextSeq)
                }
            },
        )
    }

    @Query(
        "SELECT * FROM location_logs WHERE user_id = :userId AND device_id = :deviceId " +
            "AND (timestamp < :before OR (timestamp = :before AND sample_id < :beforeSampleId)) " +
            "ORDER BY timestamp DESC, sample_id DESC LIMIT :limit",
    )
    suspend fun before(
        userId: String,
        deviceId: String,
        before: Instant,
        beforeSampleId: String,
        limit: Int,
    ): List<LocationLogEntity>

    @Insert
    suspend fun addLocationLog(locationLog: LocationLogEntity)

    @Insert
    suspend fun addLocationLogs(locationLogs: List<LocationLogEntity>)

    @Query("DELETE FROM location_logs WHERE user_id = :userId AND device_id = :deviceId AND timestamp = :timestamp")
    suspend fun deleteLocationById(
        userId: String,
        deviceId: String,
        timestamp: Instant,
    )

    @Query("DELETE FROM location_logs WHERE timestamp >= :start AND timestamp < :end")
    suspend fun deleteLogsWithinRange(
        start: Instant,
        end: Instant,
    )

    @Query("SELECT COUNT(*) FROM location_logs")
    suspend fun getLocationCount(): Int
}
