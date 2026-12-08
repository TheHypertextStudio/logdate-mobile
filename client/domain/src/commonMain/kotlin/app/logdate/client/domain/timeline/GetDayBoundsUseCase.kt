package app.logdate.client.domain.timeline

import app.logdate.client.domain.dayboundary.DayBoundarySettingsRepository
import app.logdate.client.health.DayBoundsResolution
import app.logdate.client.health.LocalFirstHealthRepository
import app.logdate.client.health.model.DayBounds
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Resolves the start and end of a user's "day" for a given calendar date.
 *
 * Reads the user's day-boundary preference and passes it to the health
 * repository. Consumers grouping multiple notes should prefer
 * [GroupNotesByDayBoundsUseCase], which handles cross-day assignment.
 */
class GetDayBoundsUseCase(
    private val healthRepository: LocalFirstHealthRepository,
    private val dayBoundarySettingsRepository: DayBoundarySettingsRepository,
) {
    suspend operator fun invoke(
        date: LocalDate,
        timeZone: TimeZone,
    ): Result<DayBounds> =
        try {
            val settings = dayBoundarySettingsRepository.getSettings()
            val bounds =
                healthRepository.getDayBoundsForDate(
                    date = date,
                    timeZone = timeZone,
                    sleepBasedBoundariesEnabled = settings.sleepBasedBoundariesEnabled,
                )
            Result.success(bounds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Error getting day bounds", e)
            Result.failure(e)
        }

    /**
     * Resolves day bounds for [dates] in a single batch using the caller-provided
     * [sleepBasedBoundariesEnabled] and [resolution].
     */
    suspend fun forDates(
        dates: Set<LocalDate>,
        timeZone: TimeZone,
        sleepBasedBoundariesEnabled: Boolean,
        resolution: DayBoundsResolution = DayBoundsResolution.LOCAL_AND_REMOTE,
    ): Result<Map<LocalDate, DayBounds>> =
        try {
            val bounds =
                healthRepository.getDayBoundsForDates(
                    dates = dates,
                    timeZone = timeZone,
                    sleepBasedBoundariesEnabled = sleepBasedBoundariesEnabled,
                    resolution = resolution,
                )
            Result.success(bounds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Error getting day bounds for ${dates.size} dates", e)
            Result.failure(e)
        }
}
