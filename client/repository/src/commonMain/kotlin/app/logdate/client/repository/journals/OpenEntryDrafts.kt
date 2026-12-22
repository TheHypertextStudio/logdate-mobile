package app.logdate.client.repository.journals

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

/**
 * The drafts open in an editor right now.
 *
 * An editor saves everything it shows, so a draft changed underneath it would lose that change on
 * the next save. Whatever replaces drafts from elsewhere waits until they are closed.
 */
class OpenEntryDrafts {
    private val openByEditor = MutableStateFlow<Map<Any, Uuid>>(emptyMap())

    val ids: Flow<Set<Uuid>> = openByEditor.map { it.values.toSet() }.distinctUntilChanged()

    fun isOpen(id: Uuid): Boolean = id in openByEditor.value.values

    /** Records that [editor] now holds [id] and no other draft. */
    fun open(
        editor: Any,
        id: Uuid,
    ) = openByEditor.update { it + (editor to id) }

    /** Records that [editor] no longer holds a draft. */
    fun close(editor: Any) = openByEditor.update { it - editor }
}
