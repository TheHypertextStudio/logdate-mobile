@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.arrange

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.ui.handwriting.HandwritingPreview
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.onEach
import kotlin.uuid.Uuid

/** Reads the ink of handwritten pages as they come into view. A page is large, so few are kept. */
class HandwrittenPages(
    private val notesRepository: JournalNotesRepository,
) {
    private val recent = LinkedHashMap<Uuid, JournalNote.Handwriting>()

    /** The page as it was last read, so one that scrolls back into view is there at once. */
    fun recent(noteId: Uuid): JournalNote.Handwriting? = recent[noteId]

    /** The page, again each time it is written on. */
    fun observe(noteId: Uuid): Flow<JournalNote.Handwriting> =
        notesRepository
            .observeNoteById(noteId)
            .filterIsInstance<JournalNote.Handwriting>()
            .onEach { page ->
                recent.remove(noteId)
                recent[noteId] = page
                if (recent.size > KEPT_PAGES) recent.remove(recent.keys.first())
            }

    private companion object {
        /** About as many as fill one large screen. */
        const val KEPT_PAGES = 40
    }
}

/** Where handwriting in the Library is read from. Null where there is none to read. */
val LocalHandwrittenPages = staticCompositionLocalOf<HandwrittenPages?> { null }

/** A handwritten page on its paper. The ink fades in once it has been read. */
@Composable
internal fun HandwrittenPage(
    noteId: Uuid,
    modifier: Modifier = Modifier,
) {
    val pages = LocalHandwrittenPages.current
    val page by produceState(pages?.recent(noteId), noteId, pages) {
        value = pages?.recent(noteId)
        pages?.observe(noteId)?.collect { value = it }
    }
    // The paper is white in every theme, as it is where it was written.
    Box(modifier.background(Color.White)) {
        Presence(value = page, axis = PresenceAxis.Fade) { note ->
            HandwritingPreview(note.document, Modifier.fillMaxSize(), unreadable = note.unreadableContent != null)
        }
    }
}

/** Width over height of a handwritten page. */
internal const val HANDWRITTEN_PAGE_SHAPE = 3f / 4f
