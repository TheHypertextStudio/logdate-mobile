package app.logdate.feature.editor.ui.drop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.ui.common.DroppedItems
import app.logdate.ui.common.isMediaMimeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a new entry starts with after something was dropped on New entry.
 *
 * @property attachments copies in LogDate's store, in the order they were dropped.
 * @property problem why some of what was dropped is missing, or null when it is all here.
 */
data class NewEntryDrop(
    val attachments: List<String> = emptyList(),
    val text: String? = null,
    val problem: MediaImportProblem? = null,
) {
    /** Whether there is anything to start an entry with. */
    val hasContent: Boolean get() = attachments.isNotEmpty() || text != null
}

/**
 * @property isPreparing whether dropped files are being copied into LogDate.
 * @property ready what to start an entry with, until [NewEntryDropViewModel.onOpened].
 */
data class NewEntryDropUiState(
    val isPreparing: Boolean = false,
    val ready: NewEntryDrop? = null,
)

/**
 * Turns what is dropped on New entry into the start of an entry. Files are copied first, because
 * they can't be read once the drag is over.
 */
class NewEntryDropViewModel(
    private val copyIntoLogDate: suspend (uri: String) -> String,
) : ViewModel() {
    private val state = MutableStateFlow(NewEntryDropUiState())

    val uiState: StateFlow<NewEntryDropUiState> = state.asStateFlow()

    /** Takes [dropped], unless an earlier drop is still being copied. Answers whether it did. */
    fun take(dropped: DroppedItems): Boolean {
        val drop = routeDroppedItems(dropped.items)
        val hasOtherFiles = dropped.items.any { it.uri != null && it.text == null && !isMediaMimeType(it.mimeType) }
        if (state.value.isPreparing || (drop.mediaUris.isEmpty() && drop.texts.isEmpty() && !hasOtherFiles)) {
            dropped.release()
            return false
        }
        state.update { it.copy(isPreparing = true) }
        viewModelScope.launch {
            try {
                val files = importEntryFiles(drop.mediaUris, copyIntoLogDate)
                val ready =
                    NewEntryDrop(
                        attachments = files.uris.distinct(),
                        text = drop.texts.joinToString("\n\n").ifBlank { null },
                        problem = files.problems.firstOrNull() ?: MediaImportProblem.Unsupported.takeIf { hasOtherFiles },
                    )
                state.update { it.copy(ready = ready) }
            } finally {
                state.update { it.copy(isPreparing = false) }
                dropped.release()
            }
        }
        return true
    }

    fun onOpened() = state.update { it.copy(ready = null) }
}
