package app.logdate.client.health

import app.logdate.client.health.datasource.InMemoryLocalHealthDataSource
import app.logdate.client.health.datasource.RemoteHealthDataSource
import app.logdate.client.health.model.DayBounds
import app.logdate.client.health.model.SleepSession
import app.logdate.client.health.model.TimeOfDay
import app.logdate.client.health.util.LogdatePreferencesDataSource
import app.logdate.client.health.util.UserPreferences
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class DefaultLocalFirstHealthRepositoryTest {
    private val timeZone = TimeZone.UTC

    @Test
    fun `getDayBoundsForDates across 30 dates queries remote and preferences once`() =
        runTest {
            val remote =
                FakeRemoteHealthDataSource().apply {
                    sessions =
                        listOf(
                            SleepSession(
                                id = "wake-mar-10",
                                startTime = localInstant(2025, 3, 9, 23, 0),
                                endTime = localInstant(2025, 3, 10, 7, 30),
                            ),
                            SleepSession(
                                id = "bed-mar-10",
                                startTime = localInstant(2025, 3, 10, 23, 45),
                                endTime = localInstant(2025, 3, 11, 7, 15),
                            ),
                        )
                }
            val prefs = FakePreferencesDataSource(UserPreferences(dayStartHour = 5))
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = prefs,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val startDate = LocalDate(2025, 3, 1)
            val dates = (0 until 30).map { startDate.plus(it, DateTimeUnit.DAY) }.toSet()

            val result = repository.getDayBoundsForDates(dates, timeZone)

            assertEquals(30, result.size)
            assertEquals(1, remote.getSleepSessionsCalls)
            assertEquals(1, remote.isAvailableCalls)
            assertEquals(1, remote.hasSleepPermissionsCalls)
            assertEquals(1, prefs.getPreferencesCalls)
            assertEquals(
                listOf(localInstant(2025, 2, 28, 18, 0) to localInstant(2025, 3, 31, 14, 0)),
                remote.queriedRanges,
            )
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 10, 7, 30),
                    end = localInstant(2025, 3, 10, 23, 45),
                ),
                result[LocalDate(2025, 3, 10)],
            )
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 11, 7, 15),
                    end = localInstant(2025, 3, 12, 5, 0),
                ),
                result[LocalDate(2025, 3, 11)],
            )
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 1, 5, 0),
                    end = localInstant(2025, 3, 2, 5, 0),
                ),
                result[LocalDate(2025, 3, 1)],
            )
        }

    @Test
    fun `second call over same or subset range triggers zero remote calls even when empty`() =
        runTest {
            val remote = FakeRemoteHealthDataSource()
            val prefs = FakePreferencesDataSource(UserPreferences(dayStartHour = 4))
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = prefs,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val startDate = LocalDate(2025, 3, 1)
            val fullRange = (0 until 30).map { startDate.plus(it, DateTimeUnit.DAY) }.toSet()
            val subsetRange = (5 until 15).map { startDate.plus(it, DateTimeUnit.DAY) }.toSet()

            repository.getDayBoundsForDates(fullRange, timeZone)
            repository.getDayBoundsForDates(fullRange, timeZone)
            val subsetResult = repository.getDayBoundsForDates(subsetRange, timeZone)

            assertEquals(1, remote.getSleepSessionsCalls)
            assertEquals(1, remote.isAvailableCalls)
            assertEquals(1, remote.hasSleepPermissionsCalls)
            assertEquals(subsetRange.size, subsetResult.size)
        }

    @Test
    fun `local only resolution makes zero remote calls and falls back to dayStartHour when empty`() =
        runTest {
            val remote =
                FakeRemoteHealthDataSource().apply {
                    sessions =
                        listOf(
                            SleepSession(
                                id = "wake-mar-10",
                                startTime = localInstant(2025, 3, 9, 23, 0),
                                endTime = localInstant(2025, 3, 10, 7, 30),
                            ),
                        )
                }
            val prefs = FakePreferencesDataSource(UserPreferences(dayStartHour = 6))
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = prefs,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val targetDate = LocalDate(2025, 3, 10)

            val result =
                repository.getDayBoundsForDates(
                    dates = setOf(targetDate),
                    timeZone = timeZone,
                    sleepBasedBoundariesEnabled = true,
                    resolution = DayBoundsResolution.LOCAL_ONLY,
                )

            assertEquals(0, remote.getSleepSessionsCalls)
            assertEquals(0, remote.isAvailableCalls)
            assertEquals(0, remote.hasSleepPermissionsCalls)
            assertEquals(1, prefs.getPreferencesCalls)
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 10, 6, 0),
                    end = localInstant(2025, 3, 11, 6, 0),
                ),
                result[targetDate],
            )
        }

    @Test
    fun `local only resolution uses cached sleep sessions without remote calls`() =
        runTest {
            val remote =
                FakeRemoteHealthDataSource().apply {
                    sessions =
                        listOf(
                            SleepSession(
                                id = "wake-mar-10",
                                startTime = localInstant(2025, 3, 9, 23, 0),
                                endTime = localInstant(2025, 3, 10, 7, 30),
                            ),
                            SleepSession(
                                id = "bed-mar-10",
                                startTime = localInstant(2025, 3, 10, 23, 45),
                                endTime = localInstant(2025, 3, 11, 7, 0),
                            ),
                        )
                }
            val prefs = FakePreferencesDataSource(UserPreferences(dayStartHour = 6))
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = prefs,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val targetDate = LocalDate(2025, 3, 10)

            repository.getDayBoundsForDates(
                dates = setOf(targetDate),
                timeZone = timeZone,
                resolution = DayBoundsResolution.LOCAL_AND_REMOTE,
            )
            val result =
                repository.getDayBoundsForDates(
                    dates = setOf(targetDate),
                    timeZone = timeZone,
                    resolution = DayBoundsResolution.LOCAL_ONLY,
                )

            assertEquals(1, remote.getSleepSessionsCalls)
            assertEquals(1, remote.isAvailableCalls)
            assertEquals(1, remote.hasSleepPermissionsCalls)
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 10, 7, 30),
                    end = localInstant(2025, 3, 10, 23, 45),
                ),
                result[targetDate],
            )
        }

    @Test
    fun `sleepBasedBoundariesEnabled false uses preferences with zero remote calls and one pref read`() =
        runTest {
            val remote = FakeRemoteHealthDataSource()
            val prefs = FakePreferencesDataSource(UserPreferences(dayStartHour = 5, dayEndHour = 2))
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = prefs,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val startDate = LocalDate(2025, 3, 1)
            val dates = (0 until 10).map { startDate.plus(it, DateTimeUnit.DAY) }.toSet()

            val result =
                repository.getDayBoundsForDates(
                    dates = dates,
                    timeZone = timeZone,
                    sleepBasedBoundariesEnabled = false,
                )

            assertEquals(0, remote.getSleepSessionsCalls)
            assertEquals(0, remote.isAvailableCalls)
            assertEquals(0, remote.hasSleepPermissionsCalls)
            assertEquals(1, prefs.getPreferencesCalls)
            assertEquals(
                DayBounds(
                    start = localInstant(2025, 3, 1, 5, 0),
                    end = localInstant(2025, 3, 2, 2, 0),
                ),
                result[LocalDate(2025, 3, 1)],
            )
        }

    @Test
    fun `getSleepSessions caches empty range negatively across repeated and subset queries`() =
        runTest {
            val remote = FakeRemoteHealthDataSource()
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = FakePreferencesDataSource(UserPreferences()),
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )
            val start = localInstant(2025, 3, 1, 0, 0)
            val end = localInstant(2025, 3, 10, 0, 0)

            assertEquals(emptyList(), repository.getSleepSessions(start, end))
            assertEquals(emptyList(), repository.getSleepSessions(start, end))
            assertEquals(emptyList(), repository.getSleepSessions(start + 2.hours, end - 2.hours))

            assertEquals(1, remote.getSleepSessionsCalls)
            assertEquals(1, remote.isAvailableCalls)
            assertEquals(1, remote.hasSleepPermissionsCalls)
        }

    @Test
    fun `wider range after subset query refreshes from remote instead of truncating to partial cache`() =
        runTest {
            val march10 = LocalDate(2025, 3, 10)
            val march20 = LocalDate(2025, 3, 20)
            val remote =
                FakeRemoteHealthDataSource().apply {
                    sessions =
                        listOf(
                            SleepSession(
                                id = "wake-mar-10",
                                startTime = localInstant(2025, 3, 9, 23, 0),
                                endTime = localInstant(2025, 3, 10, 7, 30),
                            ),
                            SleepSession(
                                id = "wake-mar-20",
                                startTime = localInstant(2025, 3, 19, 22, 30),
                                endTime = localInstant(2025, 3, 20, 6, 45),
                            ),
                        )
                }
            val repository =
                DefaultLocalFirstHealthRepository(
                    localDataSource = InMemoryLocalHealthDataSource(),
                    remoteDataSource = remote,
                    preferencesDataSource = FakePreferencesDataSource(UserPreferences(dayStartHour = 4)),
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )

            repository.getDayBoundsForDates(setOf(march10), timeZone)
            val widened = repository.getDayBoundsForDates(setOf(march10, march20), timeZone)

            assertEquals(2, remote.getSleepSessionsCalls)
            assertEquals(localInstant(2025, 3, 10, 7, 30), widened[march10]?.start)
            assertEquals(localInstant(2025, 3, 20, 6, 45), widened[march20]?.start)
        }

    @Test
    fun `inMemoryLocalHealthDataSource merges adjacent ranges and filters overlapping sessions`() =
        runTest {
            val local = InMemoryLocalHealthDataSource()
            val t0 = localInstant(2025, 3, 10, 22, 0)
            val t1 = localInstant(2025, 3, 11, 0, 0)
            val t2 = localInstant(2025, 3, 11, 6, 0)
            val t3 = localInstant(2025, 3, 11, 8, 0)
            val spanningSession = SleepSession(id = "spanning", startTime = t0, endTime = t3)

            local.storeSleepSessions(listOf(spanningSession))
            local.markRangeCached(t0, t1)
            local.markRangeCached(t1, t3)
            local.markRangeCached(t3, t0)

            assertTrue(local.hasCachedRange(t0, t3))
            assertFalse(local.hasCachedRange(t3, t0))
            assertEquals(listOf(spanningSession), local.getSleepSessions(t1, t2))
        }

    private fun localInstant(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
    ): Instant = LocalDateTime(year, month, day, hour, minute).toInstant(timeZone)

    private class FakePreferencesDataSource(
        private val preferences: UserPreferences,
    ) : LogdatePreferencesDataSource {
        var getPreferencesCalls = 0

        override suspend fun getPreferences(): UserPreferences {
            getPreferencesCalls++
            return preferences
        }
    }

    private class FakeRemoteHealthDataSource : RemoteHealthDataSource {
        var availability = HealthDataAvailability.AVAILABLE
        var sleepPermissionsGranted = true
        var sessions: List<SleepSession> = emptyList()
        var isAvailableCalls = 0
        var hasSleepPermissionsCalls = 0
        var getSleepSessionsCalls = 0
        val queriedRanges = mutableListOf<Pair<Instant, Instant>>()

        override suspend fun getAvailability(): HealthDataAvailability = availability

        override suspend fun isAvailable(): Boolean {
            isAvailableCalls++
            return availability == HealthDataAvailability.AVAILABLE
        }

        override suspend fun hasSleepPermissions(): Boolean {
            hasSleepPermissionsCalls++
            return sleepPermissionsGranted
        }

        override suspend fun requestSleepPermissions(): Boolean = sleepPermissionsGranted

        override suspend fun getSleepSessions(
            start: Instant,
            end: Instant,
        ): List<SleepSession> {
            getSleepSessionsCalls++
            queriedRanges.add(start to end)
            return sessions.filter { it.endTime > start && it.startTime < end }
        }

        override suspend fun getAverageWakeUpTime(
            timeZone: TimeZone,
            days: Int,
        ): TimeOfDay? = null

        override suspend fun getAverageSleepTime(
            timeZone: TimeZone,
            days: Int,
        ): TimeOfDay? = null
    }
}
