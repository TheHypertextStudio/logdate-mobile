package app.logdate.wear.launch

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.SyncableJournalNotesRepository
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.wear.capture.WatchCaptureWriteGuard
import app.logdate.wear.capture.WatchRemovedException
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import kotlin.uuid.Uuid

/** What could be read from a journal that was set aside. */
internal data class SetAsideContent(
    val notes: List<JournalNote>,
    /** Notes the old journal still had to send, or null when that list couldn't be read. */
    val waitingToSend: Set<Uuid>?,
    /** Notes deleted on the watch whose deletion the old journal still had to send. */
    val deletionsToSend: Set<Uuid> = emptySet(),
    /** Rows that couldn't be read, which stay only in the set-aside files. */
    val unreadableRows: Int = 0,
)

/** A set-aside journal opened for reading. Reading never throws; what can't be read is counted. */
internal interface SetAsideJournal : AutoCloseable {
    suspend fun read(): SetAsideContent
}

/**
 * Puts the moments of journals [JournalSetAside] moved away back into the watch's journal, so a journal
 * that couldn't be opened costs only the rows that are actually damaged.
 *
 * Each folder under [setAsideRoot] is read once and gets a marker afterwards: [RECOVERED] when its
 * moments went into the journal, [UNREADABLE] when no key opens it or it holds no journal. Its files
 * are never deleted, so a later version can still read what this one couldn't.
 *
 * A moment the old journal still had to send is saved as new, so it is sent. A moment the phone or
 * LogDate Cloud already holds is saved only on the watch, so an older copy never replaces a newer one
 * there. A moment already in the journal is left as it is. When [open] throws (for example while the
 * watch has no room for the copy it reads from), the folder gets no marker and is tried at the next
 * launch.
 */
internal class SetAsideJournalRecovery(
    private val setAsideRoot: File,
    private val open: suspend (folder: File) -> SetAsideJournal?,
    private val notes: SyncableJournalNotesRepository,
    private val outbox: SyncMetadataService,
    private val captureGuard: WatchCaptureWriteGuard = WatchCaptureWriteGuard.Unrestricted,
) {
    /** @return how many moments went back into the journal. */
    suspend fun recoverAll(): Int {
        var restored = 0
        for (folder in pendingFolders()) {
            try {
                restored += recover(folder)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (removed: WatchRemovedException) {
                Napier.i("The watch is being removed; set-aside journals stay as they are")
                return restored
            } catch (error: Exception) {
                Napier
                    .w(
                        "Couldn't read the set-aside journal ${folder.name} yet; it is tried again at the next launch",
                        error,
                    )
            }
        }
        return restored
    }

    private fun pendingFolders(): List<File> =
        setAsideRoot
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory && !File(it, RECOVERED).exists() && !File(it, UNREADABLE).exists() }
            .sortedBy { it.name }

    private suspend fun recover(folder: File): Int {
        if (!File(folder, DATABASE_FILE).isFile) {
            mark(folder, UNREADABLE, "no journal file")
            return 0
        }
        val journal = open(folder)
        if (journal == null) {
            mark(folder, UNREADABLE, "no key opens it")
            Napier.w("No key opens the set-aside journal ${folder.name}; its files stay")
            return 0
        }
        val content = journal.use { it.read() }
        val tally = captureGuard.write { restore(content) }
        mark(
            folder,
            RECOVERED,
            "restored=${tally.restored} present=${tally.present} failed=${tally.failed} unreadable=${content.unreadableRows}",
        )
        Napier.i("Restored ${tally.restored} moment(s) from the set-aside journal ${folder.name}")
        return tally.restored
    }

    private suspend fun restore(content: SetAsideContent): Tally {
        val tally = Tally()
        for (note in content.notes) {
            try {
                when {
                    notes.getNoteById(note.uid) != null -> {
                        tally.present++
                    }

                    content.waitingToSend == null || note.uid in content.waitingToSend -> {
                        notes.create(note)
                        tally.restored++
                    }

                    else -> {
                        notes.createFromSync(note)
                        tally.restored++
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (removed: WatchRemovedException) {
                throw removed
            } catch (error: Exception) {
                tally.failed++
                Napier.w("Couldn't restore moment ${note.uid} from a set-aside journal; it stays in its files", error)
            }
        }
        for (id in content.deletionsToSend) {
            if (notes.getNoteById(id) ==
                null
            ) {
                outbox.enqueuePending(id.toString(), EntityType.NOTE, PendingOperation.DELETE)
            }
        }
        return tally
    }

    private fun mark(
        folder: File,
        marker: String,
        detail: String,
    ) {
        try {
            File(folder, marker).writeText(detail)
        } catch (error: IOException) {
            // Without a marker the folder is read again at the next launch, which restores nothing twice.
            Napier.w("Couldn't mark the set-aside journal ${folder.name}", error)
        }
    }

    private class Tally {
        var restored = 0
        var present = 0
        var failed = 0
    }

    companion object {
        const val RECOVERED = "recovered"
        const val UNREADABLE = "unreadable"
        const val DATABASE_FILE = "logdate"
    }
}
