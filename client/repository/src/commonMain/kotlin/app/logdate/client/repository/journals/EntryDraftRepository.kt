@file:OptIn(ExperimentalSerializationApi::class)

package app.logdate.client.repository.journals

import app.logdate.shared.model.location.VisitMemoryContext
import app.logdate.util.UuidSerializer
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A repository for managing entry drafts.
 *
 */
interface EntryDraftRepository {
    /** Commits all editor fields together, preserving creation time for an existing draft. */
    suspend fun saveDraftSnapshot(draft: EntryDraft): Uuid {
        check(draft.editBase == null) { "This draft repository cannot preserve entry edit history" }
        return createDraft(draft.id, draft.notes, draft.pendingMedia, draft.selectedJournalIds, draft.visitContext, draft.markId)
    }

    /**
     * Ensures the draft owning [blockId] durably records [path] under [ownerId], returning its
     * draft ID. Implementations whose in-memory state already reflects [path] and [ownerId] can
     * adopt the draft directly without rewriting storage; otherwise this falls back to
     * [checkpointRecording].
     */
    suspend fun prepareRecording(
        blockId: Uuid,
        path: String,
        ownerId: String,
    ): Uuid? = checkpointRecording(blockId, path, ownerId)

    suspend fun checkpointRecording(
        blockId: Uuid,
        path: String,
        ownerId: String,
    ): Uuid? = null

    suspend fun completeRecording(
        blockId: Uuid,
        path: String,
        durationMs: Long,
        ownerId: String,
        quietSave: Boolean,
    ): Uuid? = null

    suspend fun acknowledgeQuietSave(draftId: Uuid) = Unit

    /**
     * Returns a flow containing all of the current user's entry drafts.
     */
    fun getDrafts(): Flow<List<EntryDraft>>

    /**
     * Retrieves the draft with the given ID.
     *
     * @return A result containing the entry draft, otherwise a failure result if no draft with the given ID exists.
     */
    fun getDraft(uid: Uuid): Flow<Result<EntryDraft>>

    /**
     * Creates a new draft with the given content.
     *
     * @return The UID of the draft
     */
    suspend fun createDraft(notes: List<JournalNote>): Uuid

    /**
     * Creates a complete draft snapshot using the caller-provided stable [uid].
     *
     * The default implementation preserves compatibility with repositories that only
     * implement note-only drafts. Production repositories should override this method
     * so notes, pending media, and journal selection are committed atomically.
     */
    suspend fun createDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord> = emptyList(),
        selectedJournalIds: List<Uuid> = emptyList(),
    ): Uuid {
        val createdId = createDraft(notes)
        setPendingMedia(createdId, pendingMedia)
        setSelectedJournalIds(createdId, selectedJournalIds)
        return createdId
    }

    /**
     * Updates a draft with the given notes and returns its ID.
     */
    suspend fun updateDraft(
        uid: Uuid,
        notes: List<JournalNote>,
    ): Uuid

    /** Updates every durable field in a draft snapshot. */
    suspend fun updateDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord>,
        selectedJournalIds: List<Uuid> = emptyList(),
    ): Uuid {
        val updatedId = updateDraft(uid, notes)
        setPendingMedia(updatedId, pendingMedia)
        setSelectedJournalIds(updatedId, selectedJournalIds)
        return updatedId
    }

    /**
     * Replaces the [EntryDraft.pendingMedia] list of the draft with [uid].
     *
     * This is the durable record of in-flight media (e.g., audio recordings that
     * have started but not yet finalized into a [JournalNote]) so the editor can
     * survive process death and reattach the recording to its draft on relaunch.
     *
     * No-op when no draft with [uid] exists.
     */
    suspend fun setPendingMedia(
        uid: Uuid,
        pendingMedia: List<PendingMediaRecord>,
    )

    /**
     * Replaces the journals selected for a draft.
     *
     * This compatibility default lets note-only test repositories continue to compile.
     */
    suspend fun setSelectedJournalIds(
        uid: Uuid,
        selectedJournalIds: List<Uuid>,
    ) = Unit

    suspend fun createDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord>,
        selectedJournalIds: List<Uuid>,
        visitContext: VisitMemoryContext?,
    ): Uuid {
        check(visitContext == null) { "This draft repository cannot preserve visit context" }
        return createDraft(uid, notes, pendingMedia, selectedJournalIds)
    }

    suspend fun updateDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord>,
        selectedJournalIds: List<Uuid>,
        visitContext: VisitMemoryContext?,
    ): Uuid {
        check(visitContext == null) { "This draft repository cannot preserve visit context" }
        return updateDraft(uid, notes, pendingMedia, selectedJournalIds)
    }

    suspend fun createDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord>,
        selectedJournalIds: List<Uuid>,
        visitContext: VisitMemoryContext?,
        markId: String?,
    ): Uuid {
        check(markId == null) { "This draft repository cannot preserve marked moment context" }
        return createDraft(uid, notes, pendingMedia, selectedJournalIds, visitContext)
    }

    suspend fun updateDraft(
        uid: Uuid,
        notes: List<JournalNote>,
        pendingMedia: List<PendingMediaRecord>,
        selectedJournalIds: List<Uuid>,
        visitContext: VisitMemoryContext?,
        markId: String?,
    ): Uuid {
        check(markId == null) { "This draft repository cannot preserve marked moment context" }
        return updateDraft(uid, notes, pendingMedia, selectedJournalIds, visitContext)
    }

    /**
     * Deletes any drafts with the given UID.
     *
     * If no draft with the given UID exists, this is a no-op.
     */
    suspend fun deleteDraft(uid: Uuid)

    /**
     * Deletes all drafts.
     */
    suspend fun deleteAllDrafts()

    /**
     * Deletes drafts that have not been updated within [maxAge].
     *
     * @return The number of drafts deleted.
     */
    suspend fun deleteExpiredDrafts(maxAge: Duration): Int
}

/**
 * An entry draft consists of a series of journal notes produced in a single editing session.
 *
 * [pendingMedia] tracks in-flight media (e.g., audio recordings whose URI has not
 * yet been resolved) so the editor can recover the recording on relaunch. The
 * field defaults to an empty list, which keeps deserialization backward-compatible
 * with drafts written by older app versions.
 */
@Serializable
data class EntryDraft(
    @Serializable(with = UuidSerializer::class)
    val id: Uuid,
    val notes: List<JournalNote>,
    val createdAt: Instant,
    val updatedAt: Instant,
    val pendingMedia: List<PendingMediaRecord> = emptyList(),
    val selectedJournalIds: List<
        @Serializable(with = UuidSerializer::class)
        Uuid,
    > = emptyList(),
    val visitContext: VisitMemoryContext? = null,
    val markId: String? = null,
    val editBase: EntryEditBase? = null,
    val quietSave: QuietSaveOutcome? = null,
    val recordingOwners: Map<String, String> = emptyMap(),
)

@Serializable
data class QuietSaveOutcome(
    val savedAt: Instant,
    val ownerId: String,
    val acknowledged: Boolean = false,
    val blockId: String? = null,
)

/**
 * Media paths saved by Quiet Save that must survive deleting or discarding the draft.
 *
 * When [QuietSaveOutcome.blockId] is null (a draft written before the block ID was stored),
 * every audio path in the draft is treated as protected.
 */
fun EntryDraft.quietSaveMediaPaths(): Set<String> {
    val outcome = quietSave ?: return emptySet()
    val protectedBlockId = outcome.blockId
    return buildSet {
        notes
            .filterIsInstance<JournalNote.Audio>()
            .filter { protectedBlockId == null || it.uid.toString() == protectedBlockId }
            .forEach { add(it.mediaRef) }
        pendingMedia
            .filter {
                if (protectedBlockId == null) {
                    it.mediaType == PendingMediaType.AUDIO
                } else {
                    it.blockId.toString() == protectedBlockId
                }
            }.forEach { pending ->
                pending.filePath?.let(::add)
                pending.fallbackFilePath?.let(::add)
            }
    }
}

/** Type of pending media awaiting finalization or a durable destination claim. */
@Serializable
enum class PendingMediaType {
    AUDIO,
    CAMERA_PHOTO,
    CAMERA_VIDEO,
}

/**
 * A record of in-flight media owned by an [EntryDraft].
 *
 * Persisted alongside the draft so a recording started in one process can be
 * recovered by a future process — the draft is the registry, no separate
 * orphan-tracking is needed (per design: "all notes should already be associated
 * with entry drafts").
 *
 * @property filePath Absolute path on the recording device, when known. May be
 *   null for transient states where the path has not yet been resolved by the
 *   recording side.
 * @property timeZoneId IANA id of the zone the device was in when the media was
 *   started, or null for a record written before the zone was stored.
 * @property position Index among the draft's editable, persisted blocks, or null
 *   for a record written before block ordering was stored.
 */
@Serializable
data class PendingMediaRecord(
    @Serializable(with = UuidSerializer::class)
    val blockId: Uuid,
    val mediaType: PendingMediaType,
    val createdAt: Instant,
    val filePath: String? = null,
    val fallbackFilePath: String? = null,
    val timeZoneId: String? = null,
    val position: Int? = null,
    val caption: String = "",
    val transcription: String = "",
    val recordingOwnerId: String? = null,
    val checkpointAt: Instant? = null,
)
