package app.logdate.ui.common.transitions

import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

object TransitionKeys {
    const val FAB_TO_EDITOR_TRANSITION = "fab_to_editor"

    fun timelineDayTransition(date: LocalDate): String = "timeline-day-$date"

    fun libraryMediaTransition(mediaId: Uuid): String = "library-media-$mediaId"

    fun journalContainerTransition(journalId: Uuid): String = "journal-container-$journalId"

    fun noteViewerTransition(noteId: Uuid): String = "note-viewer-$noteId"
}
