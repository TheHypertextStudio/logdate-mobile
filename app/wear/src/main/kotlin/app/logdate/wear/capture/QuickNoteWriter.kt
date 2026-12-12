package app.logdate.wear.capture

import app.logdate.client.domain.activity.CaptureActivitySource
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.SystemCaptureTimeZone
import app.logdate.wear.launch.JournalFault
import app.logdate.wear.launch.journalFaultOf
import app.logdate.wear.location.WearLocationCaptureCoordinator
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Saves a feeling as a mood check-in note. */
fun interface FeelingSaver {
    /** Returns false when the check-in could not be stored. */
    suspend fun save(feeling: Feeling): Boolean

    companion object {
        /** For a recorder that offers no feelings after a save. */
        val None = FeelingSaver { false }
    }
}

/** Saves a line of text, written by voice or on the keyboard, as a note. */
fun interface TextNoteSaver {
    /** Returns false when there was nothing to save or the note could not be stored. */
    suspend fun save(text: String): Boolean
}

/**
 * What became of a quick note. Each outcome has one cause: [REFUSED] only while the watch is being
 * removed (its captures are erased), [STORAGE_FULL] when the watch has no room, and [STORAGE_FAILED]
 * only when the journal's storage failed a write after it opened and passed its check.
 */
enum class QuickSave {
    SAVED,
    NOTHING,
    REFUSED,
    STORAGE_FULL,
    STORAGE_FAILED,
}

/**
 * Saves the short notes the watch captures in a tap or two: a feeling, as a mood check-in in the
 * same `#mood:` form the check-in screen writes, and a line of written text. Each note has the
 * place when it can be read within [LOCATION_TIMEOUT_MS].
 */
class QuickNoteWriter(
    private val notesRepository: JournalNotesRepository,
    private val locationCaptureCoordinator: WearLocationCaptureCoordinator,
    private val clock: Clock = Clock.System,
    private val captureGuard: WatchCaptureWriteGuard = WatchCaptureWriteGuard.Unrestricted,
    private val captureActivity: CaptureActivitySource = CaptureActivitySource.None,
) : FeelingSaver,
    TextNoteSaver {
    override suspend fun save(feeling: Feeling): Boolean = saveFeeling(feeling) == QuickSave.SAVED

    override suspend fun save(text: String): Boolean = saveText(text) == QuickSave.SAVED

    /** Saves [feeling] as a check-in and says what happened. */
    suspend fun saveFeeling(feeling: Feeling): QuickSave = write(MomentNoteCodec.encode(feeling))

    /** Saves [text] as a note and says what happened; blank text saves nothing. */
    suspend fun saveText(text: String): QuickSave {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return QuickSave.NOTHING
        return write(trimmed)
    }

    private suspend fun write(content: String): QuickSave =
        try {
            val now = clock.now()
            val note =
                JournalNote.Text(
                    content = content,
                    uid = Uuid.random(),
                    creationTimestamp = now,
                    lastUpdated = now,
                    location =
                        extraOrNull(
                            "place",
                        ) {
                            withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
                                locationCaptureCoordinator.captureForJournalEntry()
                            }
                        },
                    timeZoneId = SystemCaptureTimeZone.currentTimeZoneId(),
                    capturedDuring = extraOrNull("activity") { captureActivity.now() },
                )
            captureGuard.write { notesRepository.create(note) }
            QuickSave.SAVED
        } catch (e: CancellationException) {
            throw e
        } catch (e: WatchRemovedException) {
            Napier.w("A note isn't stored: this watch is being removed", e)
            QuickSave.REFUSED
        } catch (e: Exception) {
            val full = journalFaultOf(e) == JournalFault.STORAGE_FULL
            Napier.e("Couldn't save a note from the watch${if (full) ": the watch is out of space" else ""}", e)
            if (full) QuickSave.STORAGE_FULL else QuickSave.STORAGE_FAILED
        }

    companion object {
        const val LOCATION_TIMEOUT_MS = 3_000L
    }
}
