package app.logdate.client.data.journals

import app.logdate.shared.model.EditorDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Drafts and application receipts share one DataStore value so neither can commit alone. */
@Serializable
internal data class ArchiveDraftStorageState(
    val drafts: List<EditorDraft> = emptyList(),
    val appliedRecoveries: Set<String> = emptySet(),
    val localDeletionIds: Set<String> = emptySet(),
    val custodyCopies: List<DraftCustodyCopy> = emptyList(),
    val pendingMutations: List<DraftMutationReceipt> = emptyList(),
) {
    fun encode(json: Json): String =
        if (appliedRecoveries.isEmpty() &&
            localDeletionIds.isEmpty() &&
            custodyCopies.isEmpty() &&
            pendingMutations.isEmpty()
        ) {
            json.encodeToString(drafts)
        } else {
            // A set keeps the order ids were added in, so the oldest deletions are the ones let go.
            json.encodeToString(copy(localDeletionIds = localDeletionIds.toList().takeLast(MAX_LOCAL_DELETIONS).toSet()))
        }

    companion object {
        /** Deletions remembered so an older copy of a draft can't bring it back; about 40 bytes each. */
        const val MAX_LOCAL_DELETIONS = 1_000

        fun decode(
            json: Json,
            value: String?,
        ): ArchiveDraftStorageState =
            when {
                value.isNullOrBlank() -> ArchiveDraftStorageState()
                value.trimStart().startsWith("[") -> ArchiveDraftStorageState(json.decodeFromString(value))
                else -> json.decodeFromString(value)
            }
    }
}
