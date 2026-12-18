package app.logdate.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How long a button shows that its action is done before it offers the action again. */
val ActionDoneResetDelay: Duration = 3.seconds

/**
 * Runs a button's action and tracks what the button should say about it.
 *
 * LogDate's rule for a button whose action has no other visible result, such as Copy: while the action runs the
 * button is busy, when it finishes the button says it is done (a check and a past-tense label) and returns to its
 * resting label after [resetAfter], and when it fails the button offers to try again. Use one of these per button
 * with [SettingsAction] instead of a status flag and a reset timer in each screen.
 */
@Stable
class ActionFeedbackState(
    private val scope: CoroutineScope,
    private val resetAfter: Duration = ActionDoneResetDelay,
) {
    /** What the button shows now. */
    var status by mutableStateOf(SettingsActionStatus.IDLE)
        private set

    private var running: Job? = null

    /** Runs [action] unless it is already running. A thrown exception marks the action failed. */
    fun run(action: suspend () -> Unit) {
        if (status == SettingsActionStatus.BUSY) return
        running?.cancel()
        status = SettingsActionStatus.BUSY
        running =
            scope.launch {
                try {
                    action()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Napier.w(failure) { "A button's action failed" }
                    status = SettingsActionStatus.FAILED
                    return@launch
                }
                status = SettingsActionStatus.SUCCEEDED
                delay(resetAfter)
                status = SettingsActionStatus.IDLE
            }
    }
}

/** Remembers an [ActionFeedbackState] for one button; [key] starts it over, for example when the copied text changes. */
@Composable
fun rememberActionFeedback(
    key: Any? = null,
    resetAfter: Duration = ActionDoneResetDelay,
): ActionFeedbackState {
    val scope = rememberCoroutineScope()
    return remember(scope, key, resetAfter) { ActionFeedbackState(scope, resetAfter) }
}
