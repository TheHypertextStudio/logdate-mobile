package app.logdate.client.repository.journals

import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Sync-aware note repository operations that bypass local outbox tracking.
 */
interface SyncableJournalNotesRepository : JournalNotesRepository {
    suspend fun createFromSync(note: JournalNote)

    /**
     * Removes this device's copy of a note. The note may still exist elsewhere, or be about to be
     * written again with newer content, so nothing else about it changes here.
     */
    suspend fun deleteFromSync(noteId: Uuid)

    /**
     * Applies a deletion someone made on another device. The note is gone everywhere, so its photo
     * or video leaves the Library too.
     */
    suspend fun applyDeletionFromSync(noteId: Uuid) = deleteFromSync(noteId)

    suspend fun updateSyncMetadata(
        note: JournalNote,
        syncVersion: Long,
        syncedAt: Instant,
    )

    suspend fun updateMediaRef(
        noteId: Uuid,
        mediaRef: String,
    )
}
