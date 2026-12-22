package app.logdate.feature.library.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.media.AddMediaResult
import app.logdate.client.domain.media.AddMediaUseCase
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/** Files on their way in: the one being added now, counted from 1, and how many there are. */
data class LibraryAddProgress(
    val current: Int,
    val total: Int,
)

/** What to tell the person once adding has finished. */
sealed interface LibraryAddOutcome {
    /** [result] says what was added and what could not be. */
    data class Finished(
        val result: AddMediaResult,
    ) : LibraryAddOutcome

    /** Undo stopped early, so some of what was added in [result] is still there. */
    data class UndoFailed(
        val result: AddMediaResult,
    ) : LibraryAddOutcome
}

/**
 * @property progress what is being added, or null when nothing is.
 * @property outcome what to tell the person, until [LibraryAddViewModel.onOutcomeShown].
 * @property itemToShow an entry whose photo the grid should scroll to, until [LibraryAddViewModel.onItemShown].
 */
data class LibraryAddUiState(
    val progress: LibraryAddProgress? = null,
    val outcome: LibraryAddOutcome? = null,
    val itemToShow: Uuid? = null,
)

/**
 * Adds photos, videos and recordings to the Library, from the picker or dropped from another app.
 *
 * One set is added at a time. Another that arrives meanwhile waits for its turn.
 */
class LibraryAddViewModel(
    private val addMedia: AddMediaUseCase,
) : ViewModel() {
    private val state = MutableStateFlow(LibraryAddUiState())
    private val turn = Mutex()

    val uiState: StateFlow<LibraryAddUiState> = state.asStateFlow()

    /** Adds [uris]. Calls [onFinished] once they are no longer read, whether or not they could be added. */
    fun add(
        uris: List<String>,
        onFinished: () -> Unit = {},
    ) {
        if (uris.isEmpty()) return onFinished()
        finishEvenIfLeft {
            try {
                turn.withLock { addNow(uris) }
            } finally {
                onFinished()
            }
        }
    }

    /** Takes out what [result] added. */
    fun undo(result: AddMediaResult) {
        finishEvenIfLeft {
            try {
                addMedia.undo(result.added)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Napier.w("Couldn't undo adding to the Library", failure)
                state.update { it.copy(outcome = LibraryAddOutcome.UndoFailed(result)) }
            }
        }
    }

    /** Scrolls the grid to the photo of the entry [noteId]. */
    fun show(noteId: Uuid) = state.update { it.copy(itemToShow = noteId) }

    fun onItemShown(noteId: Uuid) = state.update { if (it.itemToShow == noteId) it.copy(itemToShow = null) else it }

    fun onOutcomeShown(outcome: LibraryAddOutcome) = state.update { if (it.outcome === outcome) it.copy(outcome = null) else it }

    private suspend fun addNow(uris: List<String>) {
        state.update { it.copy(progress = LibraryAddProgress(1, uris.size), outcome = null) }
        val result =
            try {
                addMedia(uris) { finished ->
                    state.update { it.copy(progress = LibraryAddProgress((finished + 1).coerceAtMost(uris.size), uris.size)) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Napier.w("Couldn't add to the Library", failure)
                AddMediaResult(unreadable = uris.size)
            }
        state.update {
            it.copy(
                progress = null,
                outcome = LibraryAddOutcome.Finished(result),
                itemToShow = result.added.maxByOrNull { added -> added.takenAt }?.noteId ?: it.itemToShow,
            )
        }
    }

    /** Runs [work] to its end, so leaving the Library never drops half of what was being added. */
    private fun finishEvenIfLeft(work: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { work() } }
    }
}
