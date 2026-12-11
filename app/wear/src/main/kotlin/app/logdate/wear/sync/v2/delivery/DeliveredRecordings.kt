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
 * The watch's own recordings that a phone confirmed it holds, each with the link it was confirmed
 * over. Only these may lose their audio on the watch, and only while that link is still the current
 * one, because only that phone can send the audio back when the moment is played.
 */
interface DeliveredRecordings {
    /** Records that the phone on [linkScope] holds [noteId]'s audio, or backed it up. */
    fun markDelivered(
        noteId: Uuid,
        linkScope: String,
    )

    /** Every recording marked delivered whose audio is still on the watch, with its link. */
    fun all(): Map<Uuid, String>

    /** Records that [noteId]'s audio left the watch, so playing it fetches it from the phone. */
    fun markReleased(noteId: Uuid)

    fun isReleased(noteId: Uuid): Boolean

    fun forget(noteId: Uuid)
}

/** [DeliveredRecordings] as one shared-preferences entry per note: its ID, mapped to its link or to released. */
class SharedPreferencesDeliveredRecordings(
    private val preferences: SharedPreferences,
) : DeliveredRecordings {
    override fun markDelivered(
        noteId: Uuid,
        linkScope: String,
    ) {
        if (isReleased(noteId)) return
        preferences.edit().putString(noteId.toString(), linkScope).apply()
    }

    override fun all(): Map<Uuid, String> =
        preferences.all
            .mapNotNull { (key, value) ->
                val id = Uuid.parseOrNull(key) ?: return@mapNotNull null
                (value as? String)?.takeIf { it != RELEASED }?.let { id to it }
            }.toMap()

    override fun markReleased(noteId: Uuid) {
        preferences.edit().putString(noteId.toString(), RELEASED).commit()
    }

    override fun isReleased(noteId: Uuid): Boolean = preferences.getString(noteId.toString(), null) == RELEASED

    override fun forget(noteId: Uuid) {
        preferences.edit().remove(noteId.toString()).commit()
    }

    companion object {
        const val PREFERENCES_NAME = "wear_delivered_recordings"
        private const val RELEASED = "released"
    }
}

/**
 * Makes room for new moments by removing the audio of the oldest recordings the current phone holds.
 * It does nothing while at least [WatchStorage.ALMOST_FULL_BYTES] are free, and stops once
 * [WatchStorage.ENOUGH_FREE_BYTES] are. A moment whose audio left plays by fetching it from the phone.
 *
 * Audio stays when free space can't be read, when the watch has no current link, for a recording
 * confirmed over an earlier link (that mark is dropped), for a recording with a change still waiting to
 * be sent, and for the recording that is playing.
 *
 * @param currentLink the current link's scope, or null while the watch has none.
 * @param inUse whether a recording is being played or prepared for playing.
 * @param deleteAudio deletes a recording's own audio file: the bytes freed, 0 when no file of the
 *   watch's recordings was there, or null when it could not be deleted.
 */
class DeliveredAudioRelease(
    private val delivered: DeliveredRecordings,
    private val notes: JournalNotesRepository,
    private val outbox: SyncMetadataService,
    private val freeBytes: suspend () -> Long,
    private val currentLink: suspend () -> String?,
    private val inUse: (Uuid) -> Boolean = { false },
    private val deleteAudio: (mediaRef: String) -> Long?,
) {
    private val lock = Mutex()

    /** @return how many recordings' audio left the watch. */
    suspend fun releaseIfLow(): Int =
        lock.withLock {
            var free = freeBytes()
            // The storage checker reads 0 when free space can't be read; nothing is removed on a guess.
            if (free <= 0L || free >= WatchStorage.ALMOST_FULL_BYTES) return@withLock 0
            val link = currentLink() ?: return@withLock 0
            val waiting = outbox.getPendingUploads(EntityType.NOTE).mapTo(mutableSetOf()) { it.entityId }
            val oldestFirst =
                delivered
                    .all()
                    .mapNotNull { (id, scope) -> heldByCurrentPhone(id, scope, link) }
                    .filter { it.uid.toString() !in waiting && !inUse(it.uid) }
                    .sortedBy { it.creationTimestamp }
            var released = 0
            for (note in oldestFirst) {
                if (free >= WatchStorage.ENOUGH_FREE_BYTES) break
                val bytes = deleteAudio(note.mediaRef) ?: continue
                if (bytes > 0) delivered.markReleased(note.uid) else delivered.forget(note.uid)
                if (bytes > 0) {
                    free += bytes
                    released++
                }
            }
            if (released > 0) Napier.i("Released the audio of $released delivered recordings to make room")
            released
        }

    /** The recording, when the current phone holds it; a mark for a deleted note or another link is dropped. */
    private suspend fun heldByCurrentPhone(
        id: Uuid,
        scope: String,
        link: String,
    ): JournalNote.Audio? {
        val note = notes.getNoteById(id) as? JournalNote.Audio
        if (note == null || scope != link) {
            delivered.forget(id)
            return null
        }
        return note
    }

    /** [releaseIfLow], logging instead of failing the caller. */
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
