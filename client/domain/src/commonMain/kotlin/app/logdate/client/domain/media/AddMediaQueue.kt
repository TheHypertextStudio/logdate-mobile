package app.logdate.client.domain.media

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Files being copied into LogDate: the one being copied now, counted from 1, and how many there are. */
data class AddMediaProgress(
    val current: Int,
    val total: Int,
)

/** What to tell the person once copying has finished. */
sealed interface AddMediaOutcome {
    /** [result] says what was added and what could not be. */
    data class Finished(
        val result: AddMediaResult,
    ) : AddMediaOutcome

    /** Undo stopped early, so some of what was added in [result] is still there. */
    data class UndoFailed(
        val result: AddMediaResult,
    ) : AddMediaOutcome
}

/**
 * @property progress what is being copied, or null when nothing is.
 * @property outcome what to tell the person, until [AddMediaQueue.onOutcomeShown].
 */
data class AddMediaState(
    val progress: AddMediaProgress? = null,
    val outcome: AddMediaOutcome? = null,
)

/**
 * Copies photos, videos and recordings into LogDate for the whole app.
 *
 * It runs in [scope], which outlives any screen, so leaving the Library neither stops a copy nor hides
 * it: the account button shows [state] on every Home destination, and what came of it waits here until
 * the Library says so. Each file becomes an entry, so sync picks it up like any other entry.
 *
 * One set is copied at a time. Another that arrives meanwhile waits for its turn, and what came of both
 * is said together when the first was not shown yet.
 */
class AddMediaQueue(
    private val addMedia: AddMediaUseCase,
    private val scope: CoroutineScope,
) {
    private val current = MutableStateFlow(AddMediaState())
    private val turn = Mutex()

    val state: StateFlow<AddMediaState> = current.asStateFlow()

    /** Adds [uris]. Calls [onFinished] once they are no longer read, whether or not they could be added. */
    fun add(
        uris: List<String>,
        onFinished: () -> Unit = {},
    ) {
        if (uris.isEmpty()) return onFinished()
        scope.launch {
            try {
                turn.withLock { addNow(uris) }
            } finally {
                onFinished()
            }
        }
    }

    /** Takes out what [result] added. */
    fun undo(result: AddMediaResult) {
        scope.launch {
            try {
                addMedia.undo(result.added)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Napier.w("Couldn't undo adding files", failure)
                current.update { it.copy(outcome = AddMediaOutcome.UndoFailed(result)) }
            }
        }
    }

    fun onOutcomeShown(outcome: AddMediaOutcome) = current.update { if (it.outcome === outcome) it.copy(outcome = null) else it }

    private suspend fun addNow(uris: List<String>) {
        val unseen = (current.value.outcome as? AddMediaOutcome.Finished)?.result ?: AddMediaResult()
        current.update { AddMediaState(progress = AddMediaProgress(1, uris.size)) }
        val result =
            try {
                addMedia(uris) { finished ->
                    current.update { it.copy(progress = AddMediaProgress((finished + 1).coerceAtMost(uris.size), uris.size)) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Napier.w("Couldn't add files", failure)
                AddMediaResult(unreadable = uris.size)
            }
        current.update { AddMediaState(outcome = AddMediaOutcome.Finished(unseen + result)) }
    }
}
