package app.logdate.feature.postcards.ui

import app.logdate.feature.postcards.model.PostcardDocument

/** The versions of a canvas that undo and redo step through, oldest first and at most [LIMIT]. */
internal class CanvasHistory {
    private val past = ArrayDeque<PostcardDocument>()
    private val undone = ArrayDeque<PostcardDocument>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()

    /** Keeps [document] to come back to, before it changes. */
    fun record(document: PostcardDocument) {
        past.addLast(document)
        if (past.size > LIMIT) past.removeFirst()
        undone.clear()
    }

    /** The version before [current], or null when there is none. */
    fun undo(current: PostcardDocument): PostcardDocument? = past.removeLastOrNull()?.also { undone.addLast(current) }

    /** The version [current] was undone from, or null when there is none. */
    fun redo(current: PostcardDocument): PostcardDocument? = undone.removeLastOrNull()?.also { past.addLast(current) }

    private companion object {
        const val LIMIT = 50
    }
}
