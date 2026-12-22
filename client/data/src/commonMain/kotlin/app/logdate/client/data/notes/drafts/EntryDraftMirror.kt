package app.logdate.client.data.notes.drafts

import app.logdate.client.datastore.KeyValueStorage
import app.logdate.client.repository.journals.DraftRecoveryScope
import app.logdate.client.repository.journals.DraftRepository
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.journals.OpenEntryDrafts
import app.logdate.shared.model.EditorDraft
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Keeps the drafts the editor writes and the drafts an account backs up the same.
 *
 * The editor's drafts live only on this device; the account's are uploaded and downloaded by sync.
 * After either changes, [reconcile] takes the step [planDraftMirror] chooses for each draft. Every
 * write is refused if the draft changed after it was read, and the change that beat it starts
 * another pass.
 */
class EntryDraftMirror(
    private val deviceDrafts: OfflineFirstEntryDraftRepository,
    private val accountDrafts: DraftRepository,
    private val journals: JournalRepository,
    private val openDrafts: OpenEntryDrafts,
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    private val passes = Mutex()
    private val seenOnDevice = mutableSetOf<Uuid>()
    private var job: Job? = null

    /** Follows both sets of drafts from the first call on; later calls return the same work. */
    @OptIn(FlowPreview::class)
    fun start(): Job =
        job ?: scope
            .launch {
                combine(deviceDrafts.getDrafts(), accountDrafts.allDrafts, openDrafts.ids, ::Triple)
                    .distinctUntilChanged()
                    .debounce(SETTLE_TIME)
                    .catch { error -> Napier.e("Could not follow drafts; they will be matched the next time the app starts", error) }
                    .collect { reconcileSafely() }
            }.also { job = it }

    private suspend fun reconcileSafely() {
        try {
            reconcile()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Could not match drafts with the account; the next change tries again", error)
        }
    }

    internal suspend fun reconcile() =
        passes.withLock {
            val account = accountDrafts.getDraftRecoveryScope()
            val onDevice = deviceDrafts.getDraftSnapshotsForRecovery().associateBy(EntryDraft::id)
            // Unlike getAllDrafts, this throws when storage is unreadable instead of looking empty.
            val inAccount = accountDrafts.getAllDraftsForSync().associateBy(EditorDraft::id)
            check(accountDrafts.getDraftRecoveryScope() == account) { "The account changed while drafts were read" }

            val matches = readMatches()
            seenOnDevice += onDevice.keys
            val deviceStorageKept = matches.keys.any(onDevice::containsKey)
            val updated = matches.toMutableMap()
            try {
                for (id in onDevice.keys + inAccount.keys + matches.keys) {
                    val pair = DraftPair(id, onDevice[id], inAccount[id], account)
                    // Drafts missing from storage that was reset weren't deleted by anybody.
                    val last = matches[id].takeIf { pair.device != null || deviceStorageKept || id in seenOnDevice }
                    updated.record(id, last, mirror(pair, last))
                }
            } finally {
                // A step finished without its record is recognized by its content on the next pass.
                if (updated != matches) saveMatches(updated)
            }
        }

    private suspend fun mirror(
        pair: DraftPair,
        last: MirroredDraft?,
    ): MatchResult {
        val step =
            planDraftMirror(
                device = pair.device,
                account = pair.account,
                last = last,
                ownerId = pair.scope?.ownerId,
                now = clock.now(),
                accountDeleted =
                    pair.account == null &&
                        last != null &&
                        accountDrafts.hasLocalDeletionForRetainedRestore(pair.id, pair.id, pair.scope),
            )
        if (step.changesDevice() && openDrafts.isOpen(pair.id)) return MatchResult.Unchanged
        return apply(step, pair)
    }

    private suspend fun apply(
        step: DraftMirrorStep,
        pair: DraftPair,
    ): MatchResult =
        when (step) {
            DraftMirrorStep.Leave -> {
                MatchResult.Unchanged
            }

            DraftMirrorStep.Remember -> {
                pair.matched(pair.device, pair.account)
            }

            DraftMirrorStep.Forget -> {
                MatchResult.Gone
            }

            is DraftMirrorStep.SaveToAccount -> {
                // Saved now, so sync never mistakes it for something older than the copy it replaces.
                val saved = if (pair.account == null) step.draft else step.draft.copy(lastModifiedAt = clock.now())
                if (saveToAccount(pair, saved)) pair.matched(pair.device, saved) else MatchResult.Unchanged
            }

            is DraftMirrorStep.SaveToDevice -> {
                pair.savedToDevice(step.draft)
            }

            is DraftMirrorStep.KeepBoth -> {
                // The copy goes first: stopping in between repeats writing, never loses it.
                deviceDrafts.replaceIfUnchanged(expected = null, replacement = step.deviceCopy)
                pair.savedToDevice(step.fromAccount)
            }

            DraftMirrorStep.DeleteFromAccount -> {
                if (saveToAccount(pair, null)) MatchResult.Gone else MatchResult.Unchanged
            }

            DraftMirrorStep.DeleteFromDevice -> {
                if (deviceDrafts.deleteIfUnchanged(checkNotNull(pair.device))) MatchResult.Gone else MatchResult.Unchanged
            }
        }

    private suspend fun DraftPair.savedToDevice(draft: EntryDraft): MatchResult {
        if (!deviceDrafts.replaceIfUnchanged(expected = device, replacement = draft)) return MatchResult.Unchanged
        seenOnDevice += id
        return matched(draft, account)
    }

    private suspend fun saveToAccount(
        pair: DraftPair,
        replacement: EditorDraft?,
    ): Boolean =
        journals.compareAndSetDraftForRestore(
            id = pair.id,
            expected = pair.account,
            replacement = replacement,
            recoveryScope = journals.getDraftRecoveryScope(),
        )

    private suspend fun readMatches(): Map<Uuid, MirroredDraft> {
        val stored = storage.getStringOrThrow(MATCHES_KEY) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, MirroredDraft>>(stored).mapKeys { (id, _) -> Uuid.parse(id) }
        } catch (error: IllegalArgumentException) {
            // Without matches nothing is deleted, and drafts with the same writing match again.
            Napier.e("Matched drafts were unreadable and are being matched again", error)
            emptyMap()
        }
    }

    private suspend fun saveMatches(matches: Map<Uuid, MirroredDraft>) {
        val kept = matches.entries.sortedByDescending { it.value.deviceUpdatedAt }.take(MAX_MATCHES)
        storage.putStringOrThrow(MATCHES_KEY, json.encodeToString(kept.associate { (id, match) -> id.toString() to match }))
    }

    private data class DraftPair(
        val id: Uuid,
        val device: EntryDraft?,
        val account: EditorDraft?,
        val scope: DraftRecoveryScope?,
    ) {
        fun matched(
            device: EntryDraft?,
            account: EditorDraft?,
        ) = MatchResult.Matched(
            MirroredDraft(scope?.ownerId, checkNotNull(device).updatedAt, checkNotNull(account).lastModifiedAt),
        )
    }

    private sealed interface MatchResult {
        data object Unchanged : MatchResult

        data object Gone : MatchResult

        data class Matched(
            val match: MirroredDraft,
        ) : MatchResult
    }

    private fun MutableMap<Uuid, MirroredDraft>.record(
        id: Uuid,
        last: MirroredDraft?,
        result: MatchResult,
    ) {
        when (result) {
            MatchResult.Unchanged -> if (last == null) remove(id)
            MatchResult.Gone -> remove(id)
            is MatchResult.Matched -> put(id, result.match)
        }
    }

    private companion object {
        /** Lets the editor finish a burst of saves, including the one it makes as it closes. */
        val SETTLE_TIME = 2.seconds
        const val MATCHES_KEY = "entry_draft_matches"

        /** Beyond this the oldest matches are let go, which can bring a deleted draft back but never remove one. */
        const val MAX_MATCHES = 500
        val json = Json { ignoreUnknownKeys = true }
    }
}

private fun DraftMirrorStep.changesDevice(): Boolean =
    this is DraftMirrorStep.SaveToDevice || this is DraftMirrorStep.KeepBoth || this is DraftMirrorStep.DeleteFromDevice
