package app.logdate.wear.playback

import app.logdate.client.repository.journals.JournalNote
import kotlinx.coroutines.CancellationException

/** Chooses verified phone media without replacing a managed note's logical reference. */
class WindowPhoneAudioResolver(
    private val legacy: WearSyncedAudioResolver,
    private val enabled: suspend () -> Boolean,
    private val managed: suspend (JournalNote.Audio) -> Boolean,
    private val ownedRecording: (JournalNote.Audio) -> Boolean,
    private val prepare: suspend (JournalNote.Audio) -> String,
    private val releasedRecording: (JournalNote.Audio) -> Boolean = { false },
) : WearSyncedAudioResolver {
    override suspend fun resolvePlayableUri(note: JournalNote.Audio): Result<String> =
        try {
            // A recording whose audio left to make room is fetched back by its ID, the way the phone stores it.
            if (!enabled() || releasedRecording(note) || (!managed(note) && ownedRecording(note))) {
                legacy.resolvePlayableUri(note)
            } else {
                Result.success(prepare(note))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}
