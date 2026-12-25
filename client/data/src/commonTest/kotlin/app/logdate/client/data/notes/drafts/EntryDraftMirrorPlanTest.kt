package app.logdate.client.data.notes.drafts

import app.logdate.client.media.storage.UnavailableMediaReferences
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.EntryEditBase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.PendingMediaType
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.SerializableImageBlock
import app.logdate.shared.model.SerializableTextBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

class EntryDraftMirrorPlanTest {
    private val now = Instant.parse("2026-12-22T18:00:00Z")
    private val matchedAt = now - 10.minutes
    private val note = JournalNote.Text(creationTimestamp = matchedAt, lastUpdated = matchedAt, content = "First light")
    private val device = EntryDraft(Uuid.random(), listOf(note), createdAt = matchedAt, updatedAt = matchedAt)
    private val account = assertNotNull(device.toSyncedDraft())
    private val matched = MirroredDraft(OWNER, deviceUpdatedAt = matchedAt, accountModifiedAt = matchedAt)

    private fun EntryDraft.writing(content: String) = copy(notes = listOf(note.copy(content = content, lastUpdated = now)), updatedAt = now)

    private fun EditorDraft.writing(content: String) =
        copy(blocks = listOf((blocks.single() as SerializableTextBlock).copy(content = content)), lastModifiedAt = now)

    private fun plan(
        device: EntryDraft?,
        account: EditorDraft?,
        last: MirroredDraft?,
        owner: String? = OWNER,
        accountDeleted: Boolean = true,
    ) = planDraftMirror(device, account, last, owner, now, accountDeleted)

    @Test
    fun `a new draft on either side goes to the other`() {
        assertEquals(DraftMirrorStep.SaveToAccount(account), plan(device, null, null))
        assertEquals(device.id, assertIs<DraftMirrorStep.SaveToDevice>(plan(null, account, null)).draft.id)
    }

    @Test
    fun `the side that changed wins when the other did not`() {
        val written = device.writing("Written here")
        val received = account.writing("Written there")

        assertEquals(DraftMirrorStep.SaveToAccount(assertNotNull(written.toSyncedDraft())), plan(written, account, matched))
        assertEquals(DraftMirrorStep.SaveToDevice(assertNotNull(device.withSyncedContent(received))), plan(device, received, matched))
    }

    @Test
    fun `writing changed on both sides is all kept`() {
        val recording = PendingMediaRecord(Uuid.random(), PendingMediaType.AUDIO, now)
        val here = device.writing("Written here").copy(pendingMedia = listOf(recording))

        val step = assertIs<DraftMirrorStep.KeepBoth>(plan(here, account.writing("Written there"), matched))

        assertEquals("Written there", assertIs<JournalNote.Text>(step.fromAccount.notes.single()).content)
        assertEquals(listOf(recording), step.fromAccount.pendingMedia)
        assertEquals("Written here", assertIs<JournalNote.Text>(step.deviceCopy.notes.single()).content)
        assertEquals(emptyList(), step.deviceCopy.pendingMedia)
        assertEquals(false, step.deviceCopy.id == device.id)
    }

    @Test
    fun `matching drafts are left alone`() {
        assertEquals(DraftMirrorStep.Remember, plan(device.copy(updatedAt = now), account, matched))
    }

    @Test
    fun `a deletion on either side reaches the other`() {
        assertEquals(DraftMirrorStep.DeleteFromAccount, plan(null, account, matched))
        assertEquals(DraftMirrorStep.DeleteFromDevice, plan(device, null, matched))
        assertEquals(DraftMirrorStep.Forget, plan(null, null, matched))
    }

    @Test
    fun `a draft missing from the account without a deletion is saved there again`() {
        assertEquals(DraftMirrorStep.SaveToAccount(account), plan(device, null, matched, accountDeleted = false))
    }

    @Test
    fun `writing added after the last match survives a deletion on the other side`() {
        val written = device.writing("Still going")

        assertEquals(DraftMirrorStep.SaveToAccount(assertNotNull(written.toSyncedDraft())), plan(written, null, matched))
        assertIs<DraftMirrorStep.SaveToDevice>(plan(null, account.writing("Still going"), matched))
    }

    @Test
    fun `a recording in progress keeps its draft when the account copy is deleted`() {
        val recording = device.copy(pendingMedia = listOf(PendingMediaRecord(Uuid.random(), PendingMediaType.AUDIO, matchedAt)))

        assertEquals(DraftMirrorStep.Leave, plan(recording, null, matched))
    }

    @Test
    fun `signing out or changing account neither deletes nor shares a draft`() {
        assertEquals(DraftMirrorStep.Leave, plan(device, null, matched, owner = null))
        assertEquals(DraftMirrorStep.Leave, plan(device, null, matched, owner = "somebody-else"))
    }

    @Test
    fun `a draft written while signed out goes to the account that signs in`() {
        assertEquals(DraftMirrorStep.SaveToAccount(account), plan(device, null, matched.copy(ownerId = null)))
    }

    @Test
    fun `an edit of a saved entry stays on this device`() {
        assertEquals(DraftMirrorStep.Leave, plan(device.copy(editBase = EntryEditBase(note, scope = null)), null, null))
    }

    @Test
    fun `an account draft older than the device keeps is not brought in to be cleared`() {
        assertEquals(DraftMirrorStep.Leave, plan(null, account.copy(lastModifiedAt = now - 31.days), null))
    }

    @Test
    fun `a draft whose photo has not arrived changes neither side`() {
        val waiting = account.copy(blocks = listOf(SerializableImageBlock(Uuid.random(), matchedAt)), lastModifiedAt = now)

        assertEquals(DraftMirrorStep.Leave, plan(device, waiting, matched))
        assertEquals(DraftMirrorStep.Leave, plan(null, waiting, null))
    }

    @Test
    fun `a photo recovered on a new phone is not lost to the account copy that still misses it`() {
        val missing = UnavailableMediaReferences.nativeRestore("content://media/external/images/1")
        val photo = JournalNote.Image(creationTimestamp = matchedAt, lastUpdated = matchedAt, mediaRef = missing)
        val restored = device.copy(notes = listOf(note, photo))
        val stillMissing = assertNotNull(restored.toSyncedDraft())
        // Recovery replaces the reference without counting as a save, so neither time changes.
        val recovered = restored.copy(notes = listOf(note, photo.copy(mediaRef = "logdate-media://images/recovered.jpg")))
        val saved = assertNotNull(recovered.toSyncedDraft())

        assertEquals(DraftMirrorStep.SaveToAccount(saved), plan(recovered, stillMissing, matched))
        assertEquals(DraftMirrorStep.SaveToDevice(assertNotNull(restored.withSyncedContent(saved))), plan(restored, saved, matched))
    }

    @Test
    fun `photos recovered on different sides are all kept`() {
        val photos =
            List(2) { index ->
                JournalNote.Image(
                    creationTimestamp = matchedAt,
                    lastUpdated = matchedAt,
                    mediaRef = UnavailableMediaReferences.nativeRestore("content://media/external/images/$index"),
                )
            }

        fun recovered(index: Int) =
            photos.mapIndexed { at, photo -> if (at == index) photo.copy(mediaRef = "logdate-media://images/$at.jpg") else photo }
        val here = device.copy(notes = recovered(0))
        val there = assertNotNull(device.copy(notes = recovered(1)).toSyncedDraft())

        val step = assertIs<DraftMirrorStep.SaveToAccount>(plan(here, there, matched))

        assertEquals(
            listOf("logdate-media://images/0.jpg", "logdate-media://images/1.jpg"),
            step.draft.blocks.map { assertIs<SerializableImageBlock>(it).uri },
        )
    }

    private companion object {
        const val OWNER = "owner"
    }
}
