package app.logdate.client.domain.rewind

import app.logdate.client.repository.rewind.RewindRepository
import kotlin.uuid.Uuid

/**
 * Updates user-curated state on any persisted Rewind (hiding or restoring content blocks and
 * saving an optional closing reflection line) without altering source journal entries.
 */
class UpdateRewindCurationUseCase(
    private val rewindRepository: RewindRepository,
) {
    suspend fun hide(
        rewindId: Uuid,
        sourceId: Uuid,
    ) = rewindRepository.hideContentFromRewind(rewindId = rewindId, sourceId = sourceId)

    suspend fun unhide(
        rewindId: Uuid,
        sourceId: Uuid,
    ) = rewindRepository.unhideContentFromRewind(rewindId = rewindId, sourceId = sourceId)

    suspend fun saveClosingNote(
        rewindId: Uuid,
        note: String,
    ) {
        val trimmed = note.trim()
        if (trimmed.isEmpty()) {
            rewindRepository.clearClosingNote(rewindId = rewindId)
        } else {
            rewindRepository.saveClosingNote(rewindId = rewindId, note = trimmed)
        }
    }
}
