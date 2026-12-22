package app.logdate.client.data.notes.drafts

import app.logdate.client.data.fakes.FakeJournalDao
import app.logdate.client.data.fakes.FakeLocalEntryDraftStore
import app.logdate.client.data.fakes.FakeRemoteJournalDataSource
import app.logdate.client.data.fakes.FakeSyncMetadataService
import app.logdate.client.data.journals.CustodyStorage
import app.logdate.client.data.journals.DraftStorageScope
import app.logdate.client.data.journals.LocalFirstDraftRepository
import app.logdate.client.data.journals.OfflineFirstJournalRepository
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalMergeScope
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.OpenEntryDrafts
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.metadata.UploadScope
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.SerializableTextBlock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class EntryDraftMirrorTest {
    @Test
    fun `a draft written here is uploaded and deleting it here deletes it from the account`() =
        runTest {
            val device = Device(this)
            val id = device.drafts.createDraft(listOf(text("First light")))

            device.mirror.reconcile()
            assertEquals(listOf("First light"), device.accountWriting())
            assertEquals(PendingOperation.UPDATE, device.queuedUpload(id))

            device.drafts.deleteDraft(id)
            device.mirror.reconcile()
            assertEquals(emptyList(), device.accountWriting())
        }

    @Test
    fun `a draft from another device opens here and follows its later changes`() =
        runTest {
            val device = Device(this)
            val remote = accountDraft("Started on the tablet")
            device.account.saveDraftFromSync(remote)
            device.mirror.reconcile()
            assertEquals(listOf("Started on the tablet"), device.writing())

            device.account.saveDraftFromSync(remote.writing("Finished on the tablet"))
            device.mirror.reconcile()
            assertEquals(listOf("Finished on the tablet"), device.writing())
            assertEquals(null, device.queuedUpload(remote.id), "A downloaded draft must not be uploaded again")

            device.account.deleteDraft(remote.id)
            device.mirror.reconcile()
            assertEquals(emptyList(), device.writing())
        }

    @Test
    fun `writing from both devices is kept`() =
        runTest {
            val device = Device(this)
            val remote = accountDraft("Together")
            device.account.saveDraftFromSync(remote)
            device.mirror.reconcile()

            val here = device.snapshot(remote.id).notes.single() as JournalNote.Text
            device.drafts.updateDraft(remote.id, listOf(here.copy(content = "Written here")))
            device.account.saveDraftFromSync(remote.writing("Written there"))
            repeat(2) { device.mirror.reconcile() }

            assertEquals(setOf("Written here", "Written there"), device.writing().toSet())
            assertEquals(setOf("Written here", "Written there"), device.accountWriting().toSet())
        }

    @Test
    fun `a draft open in an editor is not replaced until it closes`() =
        runTest {
            val device = Device(this)
            val remote = accountDraft("Before")
            device.account.saveDraftFromSync(remote)
            device.mirror.reconcile()

            device.open.open(editor = this, id = remote.id)
            device.account.saveDraftFromSync(remote.writing("After"))
            device.mirror.reconcile()
            assertEquals(listOf("Before"), device.writing())

            device.open.close(editor = this)
            device.mirror.reconcile()
            assertEquals(listOf("After"), device.writing())
        }

    @Test
    fun `account storage that was reset does not delete drafts here`() =
        runTest {
            val device = Device(this)
            device.drafts.createDraft(listOf(text("Keep me")))
            device.mirror.reconcile()

            device.storage.remove(device.accountKey)
            device.mirror.reconcile()

            assertEquals(listOf("Keep me"), device.writing())
            assertEquals(listOf("Keep me"), device.accountWriting())
        }

    @Test
    fun `device storage that was reset does not delete drafts from the account`() =
        runTest {
            val first = Device(this)
            first.drafts.createDraft(listOf(text("Keep me")))
            first.mirror.reconcile()

            val restored = Device(this, storage = first.storage)
            restored.mirror.reconcile()

            assertEquals(listOf("Keep me"), restored.writing())
            assertEquals(listOf("Keep me"), restored.accountWriting())
        }

    @Test
    fun `unreadable account storage changes nothing`() =
        runTest {
            val device = Device(this)
            device.drafts.createDraft(listOf(text("Keep me")))
            device.mirror.reconcile()

            device.storage.putStringOrThrow(device.accountKey, "{ not drafts")

            assertFailsWith<IllegalArgumentException> { device.mirror.reconcile() }
            assertEquals(listOf("Keep me"), device.writing())
        }

    @Test
    fun `drafts stay with their account`() =
        runTest {
            val device = Device(this)
            device.drafts.createDraft(listOf(text("Mine")))
            device.mirror.reconcile()

            device.owner = "owner-b"
            device.mirror.reconcile()
            assertEquals(emptyList(), device.accountWriting())
            assertEquals(listOf("Mine"), device.writing())

            device.owner = "owner-a"
            device.mirror.reconcile()
            assertEquals(listOf("Mine"), device.accountWriting())
        }

    @Test
    fun `saves are matched once they settle`() =
        runTest {
            val device = Device(this)
            device.mirror.start()
            runCurrent()

            device.drafts.createDraft(listOf(text("Typing")))
            advanceTimeBy(1.seconds)
            assertTrue(device.accountWriting().isEmpty())

            advanceTimeBy(2.seconds)
            runCurrent()
            assertEquals(listOf("Typing"), device.accountWriting())
        }

    private class Device(
        test: TestScope,
        val storage: CustodyStorage = CustodyStorage(),
    ) {
        var owner = "owner-a"
        val open = OpenEntryDrafts()
        private val uploads = ScopedUploads()
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        val drafts = OfflineFirstEntryDraftRepository(FakeLocalEntryDraftStore(), test.backgroundScope)
        val account = LocalFirstDraftRepository(storage, Json, currentScope = { DraftStorageScope(owner, ORIGIN) })
        val mirror =
            EntryDraftMirror(
                deviceDrafts = drafts,
                accountDrafts = account,
                journals =
                    OfflineFirstJournalRepository(
                        journalDao = FakeJournalDao(),
                        remoteDataSource = FakeRemoteJournalDataSource(),
                        draftRepository = account,
                        syncMetadataService = uploads,
                        dispatcher = dispatcher,
                        externalScope = test.backgroundScope,
                        currentScope = { JournalMergeScope(owner, ORIGIN) },
                    ),
                openDrafts = open,
                storage = storage,
                scope = test.backgroundScope,
            )

        val accountKey get() = "editor_drafts_scope_${owner.length}:$owner:${ORIGIN.length}:$ORIGIN"

        suspend fun snapshot(id: Uuid): EntryDraft = drafts.getDraftSnapshotsForRecovery().single { it.id == id }

        suspend fun writing(): List<String> =
            drafts.getDraftSnapshotsForRecovery().flatMap { draft -> draft.notes.map { (it as JournalNote.Text).content } }

        suspend fun accountWriting(): List<String> =
            account.getAllDraftsForSync().flatMap { draft -> draft.blocks.map { (it as SerializableTextBlock).content } }

        suspend fun queuedUpload(id: Uuid): PendingOperation? =
            uploads.getPendingUploads(EntityType.DRAFT).singleOrNull { it.entityId == id.toString() }?.operation
    }

    /** Accepts uploads queued for a named account, as the stored queue does. */
    private class ScopedUploads : FakeSyncMetadataService() {
        override suspend fun enqueuePendingForScope(
            entityId: String,
            entityType: EntityType,
            operation: PendingOperation,
            scope: UploadScope,
        ) = enqueuePending(entityId, entityType, operation)
    }

    private fun text(content: String): JournalNote.Text {
        val now = Clock.System.now()
        return JournalNote.Text(creationTimestamp = now, lastUpdated = now, content = content)
    }

    private fun accountDraft(content: String): EditorDraft {
        val saved = Clock.System.now() - 5.minutes
        return EditorDraft(
            blocks = listOf(SerializableTextBlock(Uuid.random(), saved, content = content)),
            createdAt = saved,
            lastModifiedAt = saved,
        )
    }

    private fun EditorDraft.writing(content: String): EditorDraft =
        copy(
            blocks = listOf((blocks.single() as SerializableTextBlock).copy(content = content)),
            lastModifiedAt = lastModifiedAt + 1.minutes,
        )

    private companion object {
        const val ORIGIN = "https://server.example"
    }
}
