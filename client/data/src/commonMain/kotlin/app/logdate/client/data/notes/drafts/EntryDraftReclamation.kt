package app.logdate.client.data.notes.drafts

import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.media.storage.MediaReference
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.mediaRefOrNull
import app.logdate.client.repository.journals.quietSaveMediaPaths
import app.logdate.shared.model.location.VisitMemoryContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal suspend fun reconcileDraftFromStore(
    draftStore: LocalEntryDraftStore,
    draftsFlow: MutableStateFlow<Map<Uuid, EntryDraft>>,
    id: Uuid,
) = withContext(NonCancellable) {
    val stored = draftStore.getDraft(id)
    draftsFlow.value = if (stored == null) draftsFlow.value - id else draftsFlow.value + (id to stored)
}

internal fun initializeDraftRepository(
    coroutineScope: CoroutineScope,
    mutationMutex: Mutex,
    draftStore: LocalEntryDraftStore,
    draftsFlow: MutableStateFlow<Map<Uuid, EntryDraft>>,
    initializationComplete: CompletableDeferred<Unit>,
) {
    val initializationJob =
        coroutineScope.launch {
            try {
                mutationMutex.withLock {
                    draftsFlow.value = draftStore.getAllDrafts().associateBy { it.id }
                }
                initializationComplete.complete(Unit)
            } catch (error: Throwable) {
                initializationComplete.completeExceptionally(error)
                throw error
            }
        }
    initializationJob.invokeOnCompletion { error ->
        if (error != null) {
            initializationComplete.completeExceptionally(error)
        } else if (!initializationComplete.isCompleted) {
            initializationComplete.completeExceptionally(
                IllegalStateException("Draft repository initialization ended without a result"),
            )
        }
    }
}

internal suspend fun findStoredDraft(
    draftStore: LocalEntryDraftStore,
    drafts: Map<Uuid, EntryDraft>,
    initialized: Boolean,
    uid: Uuid,
): EntryDraft? = drafts[uid] ?: if (initialized) null else draftStore.getDraft(uid)

internal suspend fun saveDraftRecord(
    draftStore: LocalEntryDraftStore,
    draftsFlow: MutableStateFlow<Map<Uuid, EntryDraft>>,
    mediaReclamation: MediaReclamationJournal,
    draft: EntryDraft,
): Uuid {
    draftsFlow.value[draft.id]?.let { mediaReclamation.recordRemovedDraftMedia(it, draft) }
    draftStore.saveDraft(draft)
    draftsFlow.value = draftsFlow.value + (draft.id to draft)
    return draft.id
}

internal suspend fun resolveDraftJournalSelection(
    journalRepository: JournalRepository?,
    ids: List<Uuid>,
): List<Uuid> =
    if (ids.isEmpty()) {
        emptyList()
    } else {
        ids.map { journalRepository?.resolveJournalId(it) ?: it }.distinct()
    }

internal suspend fun saveUpdatedDraft(
    draftStore: LocalEntryDraftStore,
    draftsFlow: MutableStateFlow<Map<Uuid, EntryDraft>>,
    mediaReclamation: MediaReclamationJournal,
    journalRepository: JournalRepository?,
    existingDraft: EntryDraft,
    notes: List<JournalNote>,
    pendingMedia: List<PendingMediaRecord>,
    selectedJournalIds: List<Uuid>,
    visitContext: VisitMemoryContext?,
    markId: String?,
): Uuid {
    val updatedDraft =
        existingDraft.mergeRecordingSnapshot(
            existingDraft.copy(
                notes = notes,
                pendingMedia = pendingMedia,
                selectedJournalIds = resolveDraftJournalSelection(journalRepository, selectedJournalIds),
                updatedAt = Clock.System.now(),
                visitContext = visitContext,
                markId = markId,
            ),
        )
    mediaReclamation.recordRemovedDraftMedia(existingDraft, updatedDraft)
    draftStore.saveDraft(updatedDraft)
    draftsFlow.value = draftsFlow.value + (existingDraft.id to updatedDraft)
    return existingDraft.id
}

/** Journals media references dropped when [previous] is replaced by [replacement]. */
internal suspend fun MediaReclamationJournal.recordRemovedDraftMedia(
    previous: EntryDraft,
    replacement: EntryDraft,
) {
    if (this === MediaReclamationJournal.None) return
    val retained = draftMediaReferencesOf(replacement)
    recordDraftReclamationCandidates(draftMediaReferencesOf(previous).filterNot { it in retained })
}

/** Journals media references owned by a deleted [draft], keeping Quiet Save recordings. */
internal suspend fun MediaReclamationJournal.recordAllDraftMedia(draft: EntryDraft) {
    if (this === MediaReclamationJournal.None) return
    val protectedQuietSave = draft.quietSaveMediaPaths()
    recordDraftReclamationCandidates(draftMediaReferencesOf(draft).filterNot { it in protectedQuietSave })
}

private suspend fun MediaReclamationJournal.recordDraftReclamationCandidates(references: Iterable<String>) {
    references.forEach { reference ->
        if (MediaReference.parse(reference) !is MediaReference.External) {
            recordCandidate(reference)
        }
    }
}

private fun draftMediaReferencesOf(draft: EntryDraft): Set<String> =
    buildSet {
        draft.notes.mapNotNullTo(this, JournalNote::mediaRefOrNull)
        draft.editBase
            ?.original
            ?.mediaRefOrNull()
            ?.let(::add)
        draft.pendingMedia.forEach { pending ->
            pending.filePath?.let(::add)
            pending.fallbackFilePath?.let(::add)
        }
    }
