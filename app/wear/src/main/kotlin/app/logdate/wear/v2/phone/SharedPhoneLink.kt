package app.logdate.wear.v2.phone

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The phone lookup the first run reads, shared and started early. Startup calls [prewarm] on a watch
 * whose first run hasn't finished, so the answer is usually there by the time Start is tapped. The
 * answer is dropped [KEEP_WARM] after the last reader leaves, so a later look never starts from an
 * old answer.
 */
class SharedPhoneLink(
    lookups: Flow<PhoneLink>,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<PhoneLink?> =
        lookups.stateIn(
            scope,
            SharingStarted
                .WhileSubscribed(stopTimeoutMillis = KEEP_WARM.inWholeMilliseconds, replayExpirationMillis = 0),
            null,
        )

    /** Starts looking for the phone now and keeps looking for [PREWARM], or longer while the first run reads it. */
    fun prewarm() {
        scope.launch { withTimeoutOrNull(PREWARM) { state.collect() } }
    }

    companion object {
        val PREWARM: Duration = 2.minutes
        val KEEP_WARM: Duration = 30.seconds
    }
}
