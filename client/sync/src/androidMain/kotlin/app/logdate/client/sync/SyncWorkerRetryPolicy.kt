package app.logdate.client.sync

/** Decides what a periodic sync worker reports to WorkManager after one run. */
internal object SyncWorkerRetryPolicy {
    const val MAX_ATTEMPTS = 6

    enum class Outcome { SUCCESS, RETRY, FAILURE }

    fun decide(
        result: SyncResult,
        attemptCount: Int,
    ): Outcome {
        val hasAuthError = result.errors.any { it.type == SyncErrorType.AUTHENTICATION_ERROR }
        val underCap = attemptCount < MAX_ATTEMPTS - 1
        return when {
            result.success && !result.hasMorePending -> Outcome.SUCCESS
            result.success -> if (underCap) Outcome.RETRY else Outcome.SUCCESS
            hasAuthError -> Outcome.FAILURE
            underCap -> Outcome.RETRY
            else -> Outcome.FAILURE
        }
    }

    /**
     * What a run reports when another sync already holds the device. A periodic wake can leave
     * the work to that run and its next period. A requested sync (a backup, a policy change, a
     * restore's media readiness wake) must run after it instead: the other run may have passed
     * the phase this request was made for, and nothing else would ask again until the next period.
     */
    fun overlapping(isRequested: Boolean): Outcome = if (isRequested) Outcome.RETRY else Outcome.SUCCESS
}
