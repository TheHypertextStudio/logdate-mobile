@file:OptIn(ExperimentalCoroutinesApi::class)

package app.logdate.feature.library.ui.pick

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.domain.media.DeviceMedia
import app.logdate.client.domain.media.SaveDeviceMediaUseCase
import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.shared.model.Journal
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

/** Which action on the picked items did not finish. */
enum class LibraryPickProblem {
    Share,
    Write,
    AddToJournal,
}

/** The journals the picked items can go in, and the ones that hold every one of them. */
data class LibraryPickJournals(
    val journals: List<Journal> = emptyList(),
    val containing: Set<Uuid> = emptySet(),
)

/**
 * What is happening to the items picked in the Library.
 *
 * @property savingCount How many phone photos are being saved to LogDate right now, or null.
 * @property journals Non-null while the journal picker is open.
 * @property readyToWrite The files a new entry should open with, once they are ready.
 */
data class LibraryPickUiState(
    val savingCount: Int? = null,
    val problem: LibraryPickProblem? = null,
    val journals: LibraryPickJournals? = null,
    val readyToWrite: List<String>? = null,
)

/**
 * Shares, writes about, or files the items picked in the Library. The screen owns which items are
 * picked and passes them in, in the order they were picked.
 *
 * A picked photo may be only a link to the phone's gallery. Writing about it or adding it to a
 * journal saves it to LogDate first; sharing does not need to.
 */
class LibraryPickViewModel(
    private val saveDeviceMedia: SaveDeviceMediaUseCase,
    private val journalContentRepository: JournalContentRepository,
    private val journalRepository: JournalRepository,
    private val sharingLauncher: SharingLauncher,
) : ViewModel() {
    /** False where the platform has no way to hand files to other apps, so Share is not offered. */
    val canShare: Boolean = sharingLauncher.canShareMedia

    private val work = MutableStateFlow(LibraryPickUiState())
    private val journalPick = MutableStateFlow<JournalPick?>(null)
    private val journalChanges = Mutex()

    val uiState: StateFlow<LibraryPickUiState> =
        combine(work, journalPick.flatMapLatest(::observeJournals)) { state, journals -> state.copy(journals = journals) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryPickUiState())

    fun share(items: List<LibraryMediaItem>) {
        clearProblem()
        try {
            sharingLauncher.shareContent(mediaUris = items.map { it.uri })
        } catch (failure: Exception) {
            fail(LibraryPickProblem.Share, failure)
        }
    }

    /** Fills [LibraryPickUiState.readyToWrite] with the picked files. The screen then calls [onWriteOpened]. */
    fun writeAbout(items: List<LibraryMediaItem>) {
        if (work.value.savingCount != null) return
        viewModelScope.launch {
            try {
                val saved = saveIfNeeded(items)
                work.update { it.copy(readyToWrite = saved.map(LibraryMediaItem::uri)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                fail(LibraryPickProblem.Write, failure)
            }
        }
    }

    fun onWriteOpened() = work.update { it.copy(readyToWrite = null) }

    fun openJournals(items: List<LibraryMediaItem>) {
        if (work.value.savingCount != null) return
        clearProblem()
        journalPick.value = JournalPick(items)
    }

    /** Closes the journal picker. Returns whether anything went into a journal while it was open. */
    fun closeJournals(): Boolean {
        val pick = journalPick.value ?: return false
        journalPick.value = null
        return pick.adding.isNotEmpty() || pick.added.isNotEmpty()
    }

    /**
     * Puts every picked item in [journalId], or takes them out. Taking out right after putting in
     * undoes only what was put in, so an item that was already in the journal stays there.
     */
    fun setInJournal(
        journalId: Uuid,
        add: Boolean,
    ) {
        if (add) journalPick.update { it?.copy(adding = it.adding + journalId) }
        val opened = journalPick.value ?: return
        viewModelScope.launch {
            journalChanges.withLock {
                // The picker may have closed while an earlier change was saving; this one still counts.
                val pick = journalPick.value ?: opened
                try {
                    val changed = if (add) pick.addTo(journalId) else pick.removeFrom(journalId)
                    journalPick.update { current ->
                        current?.copy(items = changed.items, added = changed.added, adding = current.adding - journalId)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    journalPick.value = null
                    fail(LibraryPickProblem.AddToJournal, failure)
                }
            }
        }
    }

    fun clearProblem() = work.update { it.copy(problem = null) }

    private suspend fun JournalPick.addTo(journalId: Uuid): JournalPick {
        val saved = saveIfNeeded(items)
        val present = notesIn(journalId, saved)
        val missing = saved.filter { item -> item.noteIds.none(present::contains) }.map { it.noteIds.first() }
        missing.forEach { noteId -> journalContentRepository.addContentToJournal(noteId, journalId) }
        return copy(items = saved, added = added + (journalId to missing))
    }

    private suspend fun JournalPick.removeFrom(journalId: Uuid): JournalPick {
        val noteIds = added[journalId] ?: notesIn(journalId, items)
        noteIds.forEach { noteId -> journalContentRepository.removeContentFromJournal(noteId, journalId) }
        return copy(added = added - journalId)
    }

    private suspend fun notesIn(
        journalId: Uuid,
        items: List<LibraryMediaItem>,
    ): Collection<Uuid> =
        journalContentRepository
            .observeJournalsForContents(items.flatMapTo(mutableSetOf()) { it.noteIds })
            .first()
            .filterValues { journals -> journals.any { it.id == journalId } }
            .keys

    /** The same items, with every phone photo among them now saved to LogDate. */
    private suspend fun saveIfNeeded(items: List<LibraryMediaItem>): List<LibraryMediaItem> {
        val unsaved = items.filter { it.noteIds.isEmpty() }
        if (unsaved.isEmpty()) return items
        work.update { it.copy(savingCount = unsaved.size, problem = null) }
        try {
            val saved =
                unsaved
                    .map { it.uid }
                    .zip(saveDeviceMedia(unsaved.map { DeviceMedia(it.uid, it.uri, it.timestamp, it.isVideo) }))
                    .toMap()
            return items.map { item -> saved[item.uid]?.let { item.copy(uri = it.uri, noteIds = listOf(it.noteId)) } ?: item }
        } finally {
            work.update { it.copy(savingCount = null) }
        }
    }

    private fun observeJournals(pick: JournalPick?): Flow<LibraryPickJournals?> {
        if (pick == null) return flowOf(null)
        val memberships = journalContentRepository.observeJournalsForContents(pick.items.flatMapTo(mutableSetOf()) { it.noteIds })
        return combine(journalRepository.allJournalsObserved, memberships) { journals, journalsByNote ->
            val containing =
                pick.items
                    .map { item -> item.noteIds.flatMap { journalsByNote[it].orEmpty() }.mapTo(mutableSetOf(), Journal::id) }
                    .reduceOrNull<Set<Uuid>, Set<Uuid>> { all, journalIds -> all intersect journalIds }
                    .orEmpty()
            LibraryPickJournals(journals, containing + pick.adding)
        }
    }

    private fun fail(
        problem: LibraryPickProblem,
        failure: Exception,
    ) {
        Napier.e("Could not finish $problem for picked Library items", failure)
        work.update { it.copy(problem = problem) }
    }
}

/**
 * The open journal picker: the picked items, the journals being added to right now, and which notes
 * it has put in each journal since it opened.
 */
private data class JournalPick(
    val items: List<LibraryMediaItem>,
    val adding: Set<Uuid> = emptySet(),
    val added: Map<Uuid, List<Uuid>> = emptyMap(),
)
