package app.logdate.wear.sync.v2.delivery

import android.content.SharedPreferences
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.wear.storage.WatchStorage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

/**
 * The watch's own recordings that the phone confirmed it holds. Only these may lose their audio on the
 * watch, because the phone can send it back when the moment is played.
 */
interface DeliveredRecordings {
    /** Records that the phone holds [noteId]'s audio, or backed it up. */
    fun markDelivered(noteId: Uuid)

    /** Every recording marked delivered whose audio is still on the watch. */
    fun all(): Set<Uuid>

    fun forget(noteId: Uuid)
}

/** [DeliveredRecordings] as a set of note IDs in shared preferences. */
class SharedPreferencesDeliveredRecordings(
    private val preferences: SharedPreferences,
) : DeliveredRecordings {
    private val lock = Any()

    override fun markDelivered(noteId: Uuid) = edit { it + noteId.toString() }

    override fun all(): Set<Uuid> =
        synchronized(lock) {
            preferences
                .getStringSet(KEY, emptySet())
                .orEmpty()
                .mapNotNull(Uuid::parseOrNull)
                .toSet()
        }

    override fun forget(noteId: Uuid) = edit { it - noteId.toString() }

    private fun edit(change: (Set<String>) -> Set<String>) {
        synchronized(lock) {
            val current = preferences.getStringSet(KEY, emptySet()).orEmpty().toSet()
            val next = change(current)
            if (next != current) preferences.edit().putStringSet(KEY, next).commit()
        }
    }

    companion object {
        const val PREFERENCES_NAME = "wear_delivered_recordings"
        private const val KEY = "notes"
    }
}

/**
 * Makes room for new moments by removing the audio of the oldest recordings the phone already holds.
 * It does nothing while at least [WatchStorage.ALMOST_FULL_BYTES] are free, and stops once
 * [WatchStorage.ENOUGH_FREE_BYTES] are. A moment whose audio left plays by fetching it from the phone.
 *
 * A recording with a change still waiting to be sent keeps its audio.
 *
 * @param deleteAudio deletes a recording's own audio file: the bytes freed, 0 when no file of the
 *   watch's recordings was there, or null when it could not be deleted.
 */
class DeliveredAudioRelease(
    private val delivered: DeliveredRecordings,
    private val notes: JournalNotesRepository,
    private val outbox: SyncMetadataService,
    private val freeBytes: suspend () -> Long,
    private val deleteAudio: (mediaRef: String) -> Long?,
) {
    private val lock = Mutex()

    /** @return how many recordings' audio left the watch. */
    suspend fun releaseIfLow(): Int =
        lock.withLock {
            var free = freeBytes()
            if (free >= WatchStorage.ALMOST_FULL_BYTES) return@withLock 0
            val waiting = outbox.getPendingUploads(EntityType.NOTE).mapTo(mutableSetOf()) { it.entityId }
            val oldestFirst =
                delivered
                    .all()
                    .mapNotNull { id ->
                        (notes.getNoteById(id) as? JournalNote.Audio).also { if (it == null) delivered.forget(id) }
                    }.filter { it.uid.toString() !in waiting }
                    .sortedBy { it.creationTimestamp }
            var released = 0
            for (note in oldestFirst) {
                if (free >= WatchStorage.ENOUGH_FREE_BYTES) break
                val bytes = deleteAudio(note.mediaRef) ?: continue
                delivered.forget(note.uid)
                if (bytes > 0) {
                    free += bytes
                    released++
                }
            }
            if (released > 0) Napier.i("Released the audio of $released delivered recordings to make room")
            released
        }

    /** [releaseIfLow], logging instead of failing a delivery run. */
    suspend fun releaseQuietly() {
        try {
            releaseIfLow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.w("Could not release delivered audio; it stays on the watch", e)
        }
    }
}
