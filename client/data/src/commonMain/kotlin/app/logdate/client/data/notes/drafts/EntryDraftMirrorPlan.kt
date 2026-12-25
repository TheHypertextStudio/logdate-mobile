package app.logdate.client.data.notes.drafts

import app.logdate.client.repository.journals.EntryDraft
import app.logdate.shared.model.EditorDraft
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * What a draft and its account copy looked like when they last matched.
 *
 * This is what tells a deletion apart from a draft that hasn't arrived yet, and shows which side
 * changed since. [ownerId] is null for a draft matched while nobody was signed in.
 */
@Serializable
internal data class MirroredDraft(
    val ownerId: String?,
    val deviceUpdatedAt: Instant,
    val accountModifiedAt: Instant,
)

/** The one step that brings a draft on this device and its account copy back together. */
internal sealed interface DraftMirrorStep {
    /** Nothing to do, and nothing to remember. */
    data object Leave : DraftMirrorStep

    /** Both sides already match. */
    data object Remember : DraftMirrorStep

    /** The draft is gone from both sides. */
    data object Forget : DraftMirrorStep

    data class SaveToAccount(
        val draft: EditorDraft,
    ) : DraftMirrorStep

    data class SaveToDevice(
        val draft: EntryDraft,
    ) : DraftMirrorStep

    /** Both sides changed. [deviceCopy] keeps this device's writing as a draft of its own. */
    data class KeepBoth(
        val fromAccount: EntryDraft,
        val deviceCopy: EntryDraft,
    ) : DraftMirrorStep

    data object DeleteFromAccount : DraftMirrorStep

    data object DeleteFromDevice : DraftMirrorStep
}

/**
 * Chooses the step for one draft, given the copy on this device, the copy [ownerId] holds and what
 * was [last] matched. Writing is only ever removed when the last match proves somebody deleted it and
 * the other side hasn't changed since.
 *
 * [accountDeleted] is whether the account's draft storage recorded a deletion. Storage that was reset
 * holds no such record, and its missing drafts are saved to it again.
 */
internal fun planDraftMirror(
    device: EntryDraft?,
    account: EditorDraft?,
    last: MirroredDraft?,
    ownerId: String?,
    now: Instant,
    accountDeleted: Boolean,
    newId: () -> Uuid = Uuid::random,
): DraftMirrorStep {
    // Another account's draft never crosses over. One written while signed out belongs to whoever signs in.
    if (last?.ownerId != null && last.ownerId != ownerId) return DraftMirrorStep.Leave
    if (device?.editBase != null) return DraftMirrorStep.Leave
    return when {
        device == null && account == null -> if (last == null) DraftMirrorStep.Leave else DraftMirrorStep.Forget
        device == null -> planMissingFromDevice(checkNotNull(account), last, now)
        account == null -> planMissingFromAccount(device, last, ownerId, accountDeleted)
        else -> planBothPresent(device, account, last, newId)
    }
}

private fun planMissingFromDevice(
    account: EditorDraft,
    last: MirroredDraft?,
    now: Instant,
): DraftMirrorStep {
    if (last != null && account.lastModifiedAt.isSameSaveAs(last.accountModifiedAt)) return DraftMirrorStep.DeleteFromAccount
    // The device clears drafts this old, which would delete one from the account before anyone saw it.
    if (now - account.lastModifiedAt > DEVICE_DRAFT_LIFETIME) return DraftMirrorStep.Leave
    return account.toEntryDraft()?.let(DraftMirrorStep::SaveToDevice) ?: DraftMirrorStep.Leave
}

private fun planMissingFromAccount(
    device: EntryDraft,
    last: MirroredDraft?,
    ownerId: String?,
    accountDeleted: Boolean,
): DraftMirrorStep {
    val deletedElsewhere =
        accountDeleted && last != null && last.ownerId == ownerId && device.updatedAt.isSameSaveAs(last.deviceUpdatedAt)
    if (deletedElsewhere) {
        // A recording still in progress exists only here, so the draft stays.
        return if (device.pendingMedia.isEmpty()) DraftMirrorStep.DeleteFromDevice else DraftMirrorStep.Leave
    }
    return device.toSyncedDraft()?.let(DraftMirrorStep::SaveToAccount) ?: DraftMirrorStep.Leave
}

private fun planBothPresent(
    device: EntryDraft,
    account: EditorDraft,
    last: MirroredDraft?,
    newId: () -> Uuid,
): DraftMirrorStep {
    val deviceCopy = device.toSyncedDraft()
    if (deviceCopy != null && deviceCopy.hasSameContentAs(account)) return DraftMirrorStep.Remember

    val deviceChanged = last == null || !device.updatedAt.isSameSaveAs(last.deviceUpdatedAt)
    val accountChanged = last == null || !account.lastModifiedAt.isSameSaveAs(last.accountModifiedAt)
    if (deviceCopy != null && deviceChanged && !accountChanged) return DraftMirrorStep.SaveToAccount(deviceCopy)
    if (deviceCopy != null && !deviceChanged && !accountChanged && account.withMissingMediaFrom(deviceCopy) != account) {
        // Recovering a photo after moving to a new phone isn't a save. The account's copy still holds the
        // file that couldn't be opened, and must not be written over the recovered one.
        return DraftMirrorStep.SaveToAccount(deviceCopy.withMissingMediaFrom(account))
    }

    val fromAccount = device.withSyncedContent(account) ?: return DraftMirrorStep.Leave
    if (deviceCopy == null || !deviceChanged) return DraftMirrorStep.SaveToDevice(fromAccount)
    return DraftMirrorStep.KeepBoth(
        fromAccount = fromAccount,
        // The recording in progress and the marked moment stay with the draft that owns them.
        deviceCopy =
            device.copy(
                id = newId(),
                pendingMedia = emptyList(),
                markId = null,
                quietSave = null,
                recordingOwners = emptyMap(),
            ),
    )
}

/** Some storage keeps only milliseconds, so a finer difference isn't another save. */
private fun Instant.isSameSaveAs(other: Instant): Boolean = toEpochMilliseconds() == other.toEpochMilliseconds()

/** Matches how long the device keeps a draft nobody has touched. */
private val DEVICE_DRAFT_LIFETIME: Duration = 30.days
