package app.logdate.client.health

import app.logdate.client.health.datasource.LocalHealthDataSource
import app.logdate.client.health.datasource.RemoteHealthDataSource
import app.logdate.client.health.model.DayBounds
import app.logdate.client.health.model.SleepSession
import app.logdate.client.health.model.TimeOfDay
import app.logdate.client.health.util.LogdatePreferencesDataSource
import app.logdate.client.health.util.UserPreferences
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Default implementation of [LocalFirstHealthRepository] that follows the local-first pattern.
 *
 * This implementation tries to fetch data from the local cache first, and only if that fails
 * or the data is not available, it fetches from the remote source and caches the result.
 */
class DefaultLocalFirstHealthRepository(
    private val localDataSource: LocalHealthDataSource,
    private val remoteDataSource: RemoteHealthDataSource,
    private val preferencesDataSource: LogdatePreferencesDataSource,
    private val ioDispatcher: CoroutineDispatcher,
) : LocalFirstHealthRepository {
    override suspend fun getHealthDataAvailability(): HealthDataAvailability =
        withContext(ioDispatcher) {
            remoteDataSource.getAvailability()
        }

    // Implementation of HealthDataRepository methods
    override suspend fun getAvailableDataTypes(): List<String> =
        withContext(ioDispatcher) {
            if (remoteDataSource.isAvailable()) {
                try {
                    // Not all data sources will have this capability
                    // Default to an empty list if not supported
                    emptyList()
                } catch (e: Exception) {
                    Napier.e("Error getting available data types", e)
                    emptyList()
                }
            } else {
                emptyList()
            }
        }

    override suspend fun isHealthDataAvailable(): Boolean =
        withContext(ioDispatcher) {
            remoteDataSource.getAvailability() == HealthDataAvailability.AVAILABLE
        }

    override suspend fun hasSleepPermissions(): Boolean =
        withContext(ioDispatcher) {
            remoteDataSource.hasSleepPermissions()
        }

    override suspend fun requestSleepPermissions(): Boolean =
        withContext(ioDispatcher) {
            remoteDataSource.requestSleepPermissions()
        }

    override suspend fun getSleepSessions(
        start: Instant,
        end: Instant,
    ): List<SleepSession> =
        withContext(ioDispatcher) {
            try {
                if (localDataSource.hasCachedRange(start, end)) {
                    val cachedSessions = localDataSource.getSleepSessions(start, end)
                    Napier.d("Returning ${cachedSessions.size} sleep sessions from cached range")
                    return@withContext cachedSessions
                }

                if (remoteDataSource.isAvailable() && remoteDataSource.hasSleepPermissions()) {
                    Napier.d("Fetching sleep sessions from remote data source")
                    val remoteSessions = remoteDataSource.getSleepSessions(start, end)

                    if (remoteSessions.isNotEmpty()) {
                        Napier.d("Caching ${remoteSessions.size} sleep sessions")
                        localDataSource.storeSleepSessions(remoteSessions)
                    }
                    localDataSource.markRangeCached(start, end)

                    return@withContext remoteSessions
                }

                Napier.d("Remote data source not available, returning empty list")
                emptyList()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Napier.e("Error getting sleep sessions", e)
                emptyList()
            }
        }

    override suspend fun getAverageWakeUpTime(
        timeZone: TimeZone,
        days: Int,
    ): TimeOfDay? =
        withContext(ioDispatcher) {
            try {
                // Try to get from local cache first
                val localWakeUpTime = localDataSource.getAverageWakeUpTime(timeZone)
                if (localWakeUpTime != null) {
                    Napier.d("Returning average wake-up time from local cache: $localWakeUpTime")
                    return@withContext localWakeUpTime
                }

                // If not in cache, try remote
                if (remoteDataSource.isAvailable() && remoteDataSource.hasSleepPermissions()) {
                    Napier.d("Fetching average wake-up time from remote data source")
                    val remoteWakeUpTime = remoteDataSource.getAverageWakeUpTime(timeZone, days)

                    // Cache the result
                    if (remoteWakeUpTime != null) {
                        Napier.d("Caching average wake-up time: $remoteWakeUpTime")
                        localDataSource.storeAverageWakeUpTime(timeZone, remoteWakeUpTime)
                    }

                    return@withContext remoteWakeUpTime
                }

                // If remote is not available, return null
                Napier.d("Remote data source not available, returning null for average wake-up time")
                null
            } catch (e: Exception) {
                Napier.e("Error getting average wake-up time", e)
                null
            }
        }

    override suspend fun getAverageSleepTime(
        timeZone: TimeZone,
        days: Int,
    ): TimeOfDay? =
        withContext(ioDispatcher) {
            try {
                // Try to get from local cache first
                val localSleepTime = localDataSource.getAverageSleepTime(timeZone)
                if (localSleepTime != null) {
                    Napier.d("Returning average sleep time from local cache: $localSleepTime")
                    return@withContext localSleepTime
                }

                // If not in cache, try remote
                if (remoteDataSource.isAvailable() && remoteDataSource.hasSleepPermissions()) {
                    Napier.d("Fetching average sleep time from remote data source")
                    val remoteSleepTime = remoteDataSource.getAverageSleepTime(timeZone, days)

                    // Cache the result
                    if (remoteSleepTime != null) {
                        Napier.d("Caching average sleep time: $remoteSleepTime")
                        localDataSource.storeAverageSleepTime(timeZone, remoteSleepTime)
                    }

                    return@withContext remoteSleepTime
                }

                // If remote is not available, return null
                Napier.d("Remote data source not available, returning null for average sleep time")
                null
            } catch (e: Exception) {
                Napier.e("Error getting average sleep time", e)
                null
            }
        }

    /**
     * ## Fallback cascade
     *
     * 1. **Per-day sleep data** (if [sleepBasedBoundariesEnabled]): actual sleep
     *    sessions that bracket this date. Day starts at wake-up, ends at bedtime.
     * 2. **User preferences**: configured `dayStartHour` / `dayEndHour`.
     * 3. **Default**: [DEFAULT_DAY_START_HOUR] to next-day [DEFAULT_DAY_START_HOUR].
     */
    override suspend fun getDayBoundsForDate(
        date: LocalDate,
        timeZone: TimeZone,
        sleepBasedBoundariesEnabled: Boolean,
    ): DayBounds =
        getDayBoundsForDates(
            dates = setOf(date),
            timeZone = timeZone,
            sleepBasedBoundariesEnabled = sleepBasedBoundariesEnabled,
            resolution = DayBoundsResolution.LOCAL_AND_REMOTE,
        ).getValue(date)

    override suspend fun getDayBoundsForDates(
        dates: Set<LocalDate>,
        timeZone: TimeZone,
        sleepBasedBoundariesEnabled: Boolean,
        resolution: DayBoundsResolution,
    ): Map<LocalDate, DayBounds> {
        if (dates.isEmpty()) return emptyMap()

        return withContext(ioDispatcher) {
            val preferences = readPreferencesSafely()
            if (!sleepBasedBoundariesEnabled) {
                return@withContext dates.associateWith { date ->
                    computePreferredBounds(date, timeZone, preferences)
                }
            }

            val minDate = dates.min()
            val maxDate = dates.max()
            val overallStart =
                LocalDateTime(minDate.minus(1, DateTimeUnit.DAY), LocalTime(18, 0)).toInstant(timeZone)
            val overallEnd =
                LocalDateTime(maxDate.plus(1, DateTimeUnit.DAY), LocalTime(14, 0)).toInstant(timeZone)

            val allSessions = loadSleepSessionsForRange(overallStart, overallEnd, resolution)
            dates.associateWith { date ->
                val fallbackBounds = computePreferredBounds(date, timeZone, preferences)
                resolveDayBoundsFromSessions(date, timeZone, allSessions, fallbackBounds)
            }
        }
    }

    private suspend fun readPreferencesSafely(): UserPreferences =
        try {
            preferencesDataSource.getPreferences()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Error reading preferences for day bounds", e)
            UserPreferences()
        }

    private suspend fun loadSleepSessionsForRange(
        start: Instant,
        end: Instant,
        resolution: DayBoundsResolution,
    ): List<SleepSession> {
        if (resolution == DayBoundsResolution.LOCAL_ONLY) {
            return readCachedSessionsSafely(start, end)
        }

        return try {
            if (localDataSource.hasCachedRange(start, end)) {
                localDataSource.getSleepSessions(start, end)
            } else if (remoteDataSource.isAvailable() && remoteDataSource.hasSleepPermissions()) {
                val remoteSessions = remoteDataSource.getSleepSessions(start, end)
                if (remoteSessions.isNotEmpty()) {
                    localDataSource.storeSleepSessions(remoteSessions)
                }
                localDataSource.markRangeCached(start, end)
                remoteSessions
            } else {
                Napier.d("Sleep permissions not granted or health data unavailable, using preferred bounds")
                emptyList()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Error getting sleep sessions for day bounds", e)
            readCachedSessionsSafely(start, end)
        }
    }

    private suspend fun readCachedSessionsSafely(
        start: Instant,
        end: Instant,
    ): List<SleepSession> =
        try {
            localDataSource.getSleepSessions(start, end)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Error reading cached sleep sessions for day bounds", e)
            emptyList()
        }

    /**
     * Filters [allSessions] to `[D-1 18:00, D+1 14:00]` using overlap semantics, then splits
     * results into wake-up candidates (`endTime <= D 14:00`) and bedtime candidates
     * (`startTime >= D 14:00`). Each boundary falls back independently to [fallbackBounds].
     */
    private fun resolveDayBoundsFromSessions(
        date: LocalDate,
        timeZone: TimeZone,
        allSessions: List<SleepSession>,
        fallbackBounds: DayBounds,
    ): DayBounds {
        if (allSessions.isEmpty()) return fallbackBounds

        val previousDay = date.minus(1, DateTimeUnit.DAY)
        val nextDay = date.plus(1, DateTimeUnit.DAY)
        val winStart = LocalDateTime(previousDay, LocalTime(18, 0)).toInstant(timeZone)
        val winEnd = LocalDateTime(nextDay, LocalTime(14, 0)).toInstant(timeZone)

        val dateSessions =
            allSessions.filter { session ->
                session.endTime > winStart && session.startTime < winEnd
            }
        if (dateSessions.isEmpty()) return fallbackBounds

        val midday = LocalDateTime(date, LocalTime(14, 0)).toInstant(timeZone)
        val wakeUpSession = findPrimarySleepSession(dateSessions.filter { it.endTime <= midday })
        val bedtimeSession = findPrimarySleepSession(dateSessions.filter { it.startTime >= midday })

        val dayStart = wakeUpSession?.endTime
        val dayEnd = bedtimeSession?.startTime
        if (dayStart == null && dayEnd == null) return fallbackBounds

        return DayBounds(
            start = dayStart ?: fallbackBounds.start,
            end = dayEnd ?: fallbackBounds.end,
        )
    }

    /**
     * Selects the primary sleep session from a list, filtering out naps.
     * Sessions of 3+ hours are primary candidates; the longest wins.
     */
    private fun findPrimarySleepSession(sessions: List<SleepSession>): SleepSession? {
        if (sessions.isEmpty()) return null

        fun SleepSession.duration() = endTime - startTime
        val longSessions = sessions.filter { it.duration() >= 3.hours }
        return (longSessions.ifEmpty { sessions }).maxByOrNull { it.duration() }
    }

    /**
     * Computes day bounds from user preferences, falling back to [DEFAULT_DAY_START_HOUR].
     */
    private fun computePreferredBounds(
        date: LocalDate,
        timeZone: TimeZone,
        preferences: UserPreferences,
    ): DayBounds {
        val startHour = preferences.dayStartHour ?: DEFAULT_DAY_START_HOUR
        val endHour = preferences.dayEndHour

        val dayStart = LocalDateTime(date, LocalTime(startHour, 0)).toInstant(timeZone)

        if (endHour != null) {
            // The end hour wraps to the next calendar day whenever it is at or before the start
            // hour. `endHour == startHour` means a full 24-hour day (the common case, since the
            // settings UI only configures a single day-start hour) — not a zero-length day.
            val endDate = if (endHour <= startHour) date.plus(1, DateTimeUnit.DAY) else date
            val dayEnd = LocalDateTime(endDate, LocalTime(endHour, 0)).toInstant(timeZone)
            return DayBounds(start = dayStart, end = dayEnd)
        }

        val nextDay = date.plus(1, DateTimeUnit.DAY)
        val dayEnd = LocalDateTime(nextDay, LocalTime(startHour, 0)).toInstant(timeZone)
        return DayBounds(start = dayStart, end = dayEnd)
    }

    companion object {
        /**
         * Initial default hour for day boundaries when no sleep data or user
         * preference exists. Configurable in Settings > Timeline > Day boundaries.
         */
        const val DEFAULT_DAY_START_HOUR = 4
    }
}
