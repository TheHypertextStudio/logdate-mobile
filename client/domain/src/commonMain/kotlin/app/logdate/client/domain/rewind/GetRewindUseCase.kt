package app.logdate.client.domain.rewind

import app.logdate.client.repository.rewind.RewindRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * A use case that retrieves or constructs a Rewind for a given time period or by ID.
 *
 * This use case implements temporal logic to automatically generate rewinds on-demand
 * for current and past time periods, while preventing anticipation of future rewinds.
 */
class GetRewindUseCase(
    private val rewindRepository: RewindRepository,
    private val generateBasicRewindUseCase: GenerateBasicRewindUseCase,
) {
    /**
     * Retrieves a Rewind for a given time period with temporal logic and instant UX.
     *
     * This method implements the following behavior:
     * - Future dates: Return NotReady (prevents anticipation)
     * - Current/Past dates with existing rewind: Return Success immediately
     * - Current/Past dates without rewind: Return Generating immediately and trigger background generation
     *
     * This provides an "instant" UX where users can immediately navigate to rewind detail
     * views with loading states while generation happens in the background.
     *
     * @param params Information used to retrieve the Rewind.
     */
    operator fun invoke(params: RewindParams): Flow<RewindQueryResult> {
        val now = Clock.System.now()

        // Check if this is a future rewind (prevent anticipation)
        if (params.end > now) {
            Napier.d("Rewind requested for future period, returning NotReady")
            return flow { emit(RewindQueryResult.NotReady) }
        }

        return channelFlow {
            // One attempt per empty period: its outcome is sent by the attempt itself, so an
            // unrelated database change that re-emits "no Rewind" neither restarts it nor ends it early.
            var attempt: Job? = null

            // Always collect from the repository so we pick up newly saved rewinds
            rewindRepository.getRewindBetween(params.start, params.end).collect { rewind ->
                if (rewind != null) {
                    Napier.d("Found existing rewind for period")
                    attempt?.cancel()
                    attempt = null // A Rewind deleted later may be generated again
                    send(RewindQueryResult.Success(rewind))
                } else if (attempt == null) {
                    Napier.d("No rewind exists for period, triggering generation")
                    send(RewindQueryResult.Generating)
                    attempt =
                        launch {
                            // A saved Rewind arrives through the repository flow above.
                            generationOutcomeWithoutRewind(params)?.let { send(it) }
                        }
                }
            }
        }
    }

    /**
     * Generates the period's Rewind and returns what to show when that saved none, or null when it did.
     *
     * Another caller, such as the background worker, may already be generating the period. It can end
     * without saving a Rewind, which the repository never reports, so wait it out and then generate here
     * to learn the real outcome.
     */
    private suspend fun generationOutcomeWithoutRewind(params: RewindParams): RewindQueryResult? =
        try {
            var result = generateBasicRewindUseCase(params.start, params.end)
            var retries = 0
            while (result is GenerateBasicRewindResult.AlreadyInProgress && retries < MAX_IN_PROGRESS_RETRIES) {
                retries++
                Napier.d("Another caller was generating this period, trying again ($retries/$MAX_IN_PROGRESS_RETRIES)")
                result = generateBasicRewindUseCase(params.start, params.end)
            }
            when (result) {
                is GenerateBasicRewindResult.Success -> {
                    null
                }

                is GenerateBasicRewindResult.AlreadyInProgress -> {
                    Napier.w("Rewind generation remained in progress after $retries retries; reporting failure")
                    RewindQueryResult.Failed
                }

                is GenerateBasicRewindResult.NoContent -> {
                    RewindQueryResult.NoneAvailable
                }

                is GenerateBasicRewindResult.Error -> {
                    Napier.e("Failed to generate rewind: ${result.error}", result.exception)
                    RewindQueryResult.Failed
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Napier.e("Error during background rewind generation", e)
            RewindQueryResult.Failed
        }

    /**
     * Retrieves a Rewind by its unique identifier.
     *
     * @param rewindId The unique identifier of the rewind to retrieve.
     * @return Flow emitting the rewind, or null while no rewind has this id.
     */
    operator fun invoke(rewindId: kotlin.uuid.Uuid): Flow<app.logdate.shared.model.Rewind?> = rewindRepository.getRewind(rewindId)

    private companion object {
        const val MAX_IN_PROGRESS_RETRIES = 6
    }
}

/**
 * Request parameters for fetching a [Rewind].
 */
data class RewindParams(
    /**
     * The start of the time period for the Rewind.
     */
    val start: Instant,
    /**
     * The end of the time period for the Rewind.
     */
    val end: Instant,
)
