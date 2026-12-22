package app.logdate.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed

/**
 * Which items of a list or grid are selected, in the order they were selected.
 *
 * Every selectable list follows the same rules, and calls the matching function:
 * - Holding an item calls [select], so a hold never unselects.
 * - While anything is selected, a tap calls [toggle] instead of opening the item.
 * - Ctrl+click or Cmd+click calls [toggle] at any time; [isSelectionClick] tells one from a plain click.
 * - Back, Escape, and the selection bar's close button call [clear].
 *
 * Use [rememberMultiSelectState] to create an instance.
 */
@Stable
class MultiSelectState {
    var selectedIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var lastSelectedId by mutableStateOf<String?>(null)
        private set

    val hasSelection: Boolean get() = selectedIds.isNotEmpty()
    val selectionCount: Int get() = selectedIds.size

    /** Selects [id] and leaves it selected if it already was. */
    fun select(id: String) {
        selectedIds = selectedIds + id
        lastSelectedId = id
    }

    fun toggle(id: String) {
        selectedIds =
            if (id in selectedIds) {
                selectedIds - id
            } else {
                selectedIds + id
            }
        lastSelectedId = id
    }

    fun selectAll(allIds: List<String>) {
        selectedIds = allIds.toSet()
    }

    fun clear() {
        selectedIds = emptySet()
        lastSelectedId = null
    }

    fun isSelected(id: String): Boolean = id in selectedIds
}

/** Whether a click made with these modifier keys held selects an item instead of opening it. */
fun PointerKeyboardModifiers.isSelectionClick(): Boolean = isCtrlPressed || isMetaPressed

/**
 * Creates and remembers a [MultiSelectState] that survives configuration changes.
 */
@Composable
fun rememberMultiSelectState(): MultiSelectState =
    rememberSaveable(
        saver =
            Saver(
                save = { it.selectedIds.toList() },
                restore = { saved ->
                    MultiSelectState().also { state ->
                        saved.forEach { state.toggle(it) }
                    }
                },
            ),
    ) {
        MultiSelectState()
    }
