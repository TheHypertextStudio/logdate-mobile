package app.logdate.client.domain.notes

import app.logdate.client.repository.journals.JournalNotesRepository
import kotlin.uuid.Uuid

/**
 * Deletes a note everywhere. Its photo or video leaves the Library with it, unless another note
 * holds the same one.
 */
class RemoveNoteUseCase(
    private val notesRepository: JournalNotesRepository,
) {
    suspend operator fun invoke(uid: Uuid) {
        notesRepository.removeById(uid)
    }
}
