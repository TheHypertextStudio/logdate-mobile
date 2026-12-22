package app.logdate.feature.library.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.media.AddMediaOutcome
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.client.domain.media.AddMediaQueue
import app.logdate.client.domain.media.AddMediaResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * @property progress what is being copied, or null when nothing is.
 * @property outcome what to tell the person, until [LibraryAddViewModel.onOutcomeShown].
 * @property itemToShow an entry whose photo the grid should scroll to, until [LibraryAddViewModel.onItemShown].
 */
data class LibraryAddUiState(
    val progress: AddMediaProgress? = null,
    val outcome: AddMediaOutcome? = null,
    val itemToShow: Uuid? = null,
)

/**
 * Adds photos, videos and recordings to the Library, from the picker or dropped from another app.
 *
 * [queue] does the copying for the whole app. This adds only where the grid should scroll afterwards.
 */
class LibraryAddViewModel(
    private val queue: AddMediaQueue,
) : ViewModel() {
    private val itemToShow = MutableStateFlow<Uuid?>(null)

    val uiState: StateFlow<LibraryAddUiState> =
        combine(queue.state, itemToShow) { adding, item -> LibraryAddUiState(adding.progress, adding.outcome, item) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryAddUiState())

    init {
        viewModelScope.launch {
            queue.state.map { it.outcome }.distinctUntilChanged { old, new -> old === new }.collect { outcome ->
                val newest = (outcome as? AddMediaOutcome.Finished)?.result?.added?.maxByOrNull { it.takenAt }
                if (newest != null) itemToShow.value = newest.noteId
            }
        }
    }

    /** Adds [uris]. Calls [onFinished] once they are no longer read, whether or not they could be added. */
    fun add(
        uris: List<String>,
        onFinished: () -> Unit = {},
    ) = queue.add(uris, onFinished)

    /** Takes out what [result] added. */
    fun undo(result: AddMediaResult) = queue.undo(result)

    /** Scrolls the grid to the photo of the entry [noteId]. */
    fun show(noteId: Uuid) = itemToShow.update { noteId }

    fun onItemShown(noteId: Uuid) = itemToShow.update { if (it == noteId) null else it }

    fun onOutcomeShown(outcome: AddMediaOutcome) = queue.onOutcomeShown(outcome)
}
