package app.logdate.client.data.notes.drafts

import app.logdate.client.data.fakes.FakeLocalEntryDraftStore
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.PendingMediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/**
 * Exercises the [OfflineFirstEntryDraftRepository] to ensure reliable local persistence
 * and management of journal entry drafts.
 *
 * The tests focus on the repository's role as the source of truth for unsaved entries,
 * validating:
 * - Reactive updates of draft lists via Coroutine Flows
 * - Full CRUD lifecycle (creation, updates, deletion) and its persistence to the underlying store
 * - Accurate state recovery during repository initialization
 * - Graceful error handling for missing or malformed draft data
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstEntryDraftRepositoryTest {
    private lateinit var draftStore: FakeLocalEntryDraftStore
    private lateinit var testDispatcher: TestDispatcher
    private lateinit var repository: OfflineFirstEntryDraftRepository

    @Test
    fun `replaced draft media is journaled before its durable claim changes`() =
        runTest(testDispatcher) {
            val recorded = mutableListOf<String>()
            val journal = MediaReclamationJournal { reference -> recorded += reference }
            val local =
                OfflineFirstEntryDraftRepository(draftStore, CoroutineScope(testDispatcher), mediaReclamation = journal)
            val owned = "file:///data/user/0/studio.hypertext.logdate/files/media/draft.jpg"
            val draftId = local.createDraft(listOf(createTestImageNote().copy(mediaRef = owned)))

            local.updateDraft(draftId, listOf(createTestTextNote()))

            assertEquals(listOf(owned), recorded)
            assertTrue(
                local
                    .getDraft(draftId)
                    .first()
                    .getOrThrow()
                    .notes
                    .none { it is JournalNote.Image },
            )
        }

    @Test
    fun `failed candidate journal leaves the original draft intact`() =
        runTest(testDispatcher) {
            val journal = MediaReclamationJournal { error("Cannot make candidate durable") }
            val local =
                OfflineFirstEntryDraftRepository(draftStore, CoroutineScope(testDispatcher), mediaReclamation = journal)
            val draftId =
                local.createDraft(
                    listOf(
                        createTestImageNote()
                            .copy(mediaRef = "file:///data/user/0/studio.hypertext.logdate/files/media/draft.jpg"),
                    ),
                )

            assertFailsWith<IllegalStateException> { local.deleteDraft(draftId) }

            assertTrue(
                local
                    .getDraft(draftId)
                    .first()
                    .getOrThrow()
                    .notes
                    .single() is JournalNote.Image,
            )
        }

    @Test
    fun `bulk and expiry deletion record each affected draft original`() =
        runTest(testDispatcher) {
            val recorded = mutableListOf<String>()
            val local =
                OfflineFirstEntryDraftRepository(
                    draftStore,
                    CoroutineScope(testDispatcher),
                    mediaReclamation = MediaReclamationJournal { recorded += it },
                )
            val bulk = "file:///data/user/0/studio.hypertext.logdate/files/media/bulk.jpg"
            val expired = "file:///data/user/0/studio.hypertext.logdate/files/media/expired.jpg"

            local.createDraft(listOf(createTestImageNote().copy(mediaRef = bulk)))
            local.deleteAllDrafts()
            local.createDraft(listOf(createTestImageNote().copy(mediaRef = expired)))
            local.deleteExpiredDrafts((-1).days)

            assertEquals(setOf(bulk, expired), recorded.toSet())
        }

    @Test
    fun `updating a draft without changing its media does not journal reclamation candidates`() =
        runTest(testDispatcher) {
            val recorded = mutableListOf<String>()
            val journal = MediaReclamationJournal { reference -> recorded += reference }
            val local =
                OfflineFirstEntryDraftRepository(draftStore, CoroutineScope(testDispatcher), mediaReclamation = journal)
            val owned = "file:///data/user/0/studio.hypertext.logdate/files/media/draft.jpg"
            val image = createTestImageNote().copy(mediaRef = owned)
            val draftId = local.createDraft(listOf(image))

            local.updateDraft(draftId, listOf(image, createTestTextNote()))

            assertTrue(recorded.isEmpty(), "Retained media must not trigger redundant reclamation writes")
        }

    @Test
    fun `prepareRecording adopts an already-durable draft without rewriting storage or journaling reclamation`() =
        runTest(testDispatcher) {
            val backing = FakeLocalEntryDraftStore()
            var saveCalls = 0
            val countingStore =
                object : LocalEntryDraftStore by backing {
                    override suspend fun saveDraft(draft: EntryDraft) {
                        saveCalls++
                        backing.saveDraft(draft)
                    }
                }
            val recorded = mutableListOf<String>()
            val local =
                OfflineFirstEntryDraftRepository(
                    countingStore,
                    CoroutineScope(testDispatcher),
                    mediaReclamation = MediaReclamationJournal { recorded += it },
                )
            val blockId = Uuid.random()
            val path = "file:///data/user/0/studio.hypertext.logdate/files/audio_notes/take.m4a"
            val draftId =
                local.createDraft(
                    uid = Uuid.random(),
                    notes = emptyList(),
                    pendingMedia =
                        listOf(
                            PendingMediaRecord(
                                blockId = blockId,
                                mediaType = PendingMediaType.AUDIO,
                                createdAt = Clock.System.now(),
                                filePath = path,
                                recordingOwnerId = "owner",
                                checkpointAt = Clock.System.now(),
                            ),
                        ),
                )
            val savesAfterCreate = saveCalls

            assertEquals(draftId, local.prepareRecording(blockId, path, "owner"))
            assertEquals(
                savesAfterCreate,
                saveCalls,
                "Already-durable recording draft must be adopted without rewriting storage",
            )
            assertTrue(recorded.isEmpty())
            assertNull(local.prepareRecording(blockId, path, "other-owner"))
        }

    @Test
    fun `deleteExpiredDrafts skips store reads when no draft is expired`() =
        runTest(testDispatcher) {
            val backing = FakeLocalEntryDraftStore()
            var getAllCalls = 0
            val countingStore =
                object : LocalEntryDraftStore by backing {
                    override suspend fun getAllDrafts(): List<EntryDraft> {
                        getAllCalls++
                        return backing.getAllDrafts()
                    }
                }
            val local = OfflineFirstEntryDraftRepository(countingStore, CoroutineScope(testDispatcher))
            local.createDraft(listOf(createTestTextNote()))
            val readsAfterInit = getAllCalls

            assertEquals(0, local.deleteExpiredDrafts(maxAge = 30.days))
            assertEquals(readsAfterInit, getAllCalls)
        }

    @BeforeTest
    fun setup() {
        draftStore = FakeLocalEntryDraftStore()
        testDispatcher = UnconfinedTestDispatcher()

        repository =
            OfflineFirstEntryDraftRepository(
                draftStore = draftStore,
                coroutineScope = CoroutineScope(testDispatcher),
            )
    }

    @AfterTest
    fun tearDown() {
        draftStore.clear()
    }

    /**
     * Verifies that the repository initially emits an empty list of drafts when no drafts exist.
     *
     * Expected behavior: The flow should emit an empty list when first collected.
     */
    @Test
    fun `get drafts emits empty list initially`() =
        runTest(testDispatcher) {
            val drafts = repository.getDrafts().first()
            assertTrue(drafts.isEmpty())
        }

    /**
     * Tests that the repository correctly emits drafts after they are created.
     *
     * Expected behavior: After creating a draft, the repository's flow should emit
     * a list containing the created draft with the same notes that were provided.
     */
    @Test
    fun `get drafts emits drafts after creation`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote())

            repository.createDraft(notes)

            val drafts = repository.getDrafts().first()
            assertEquals(1, drafts.size)
            assertEquals(notes, drafts.first().notes)
        }

    /**
     * Tests retrieving a specific draft by ID when it exists.
     *
     * Expected behavior: When a draft with the given ID exists, getDraft should
     * return a success Result containing the correct draft with matching ID and notes.
     */
    @Test
    fun `get draft returns success for existing draft`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote())
            val draftId = repository.createDraft(notes)

            val result = repository.getDraft(draftId).first()
            assertTrue(result.isSuccess)
            assertEquals(draftId, result.getOrNull()?.id)
        }

    /**
     * Tests error handling when retrieving a non-existent draft by ID.
     *
     * Expected behavior: When no draft exists with the given ID, getDraft should
     * return a failure Result containing a NoSuchElementException.
     */
    @Test
    fun `get draft returns failure for non existent draft`() =
        runTest(testDispatcher) {
            val nonExistentId = Uuid.random()

            val result = repository.getDraft(nonExistentId).first()
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is NoSuchElementException)
        }

    /**
     * Tests creating a new draft with multiple notes.
     *
     * Expected behavior:
     * 1. The createDraft method should return a valid UUID
     * 2. The draft should be stored and be retrievable from the repository
     * 3. The draft should contain all the notes that were provided
     */
    @Test
    fun `create draft returns valid uuid`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote(), createTestImageNote())

            val draftId = repository.createDraft(notes)

            assertNotNull(draftId)
            val drafts = repository.getDrafts().first()
            assertEquals(1, drafts.size)
            assertEquals(draftId, drafts.first().id)
            assertEquals(2, drafts.first().notes.size)
        }

    /**
     * Tests that created drafts are persisted to the underlying store.
     *
     * Expected behavior: When a draft is created, it should be saved in the draft store
     * and be directly retrievable with matching notes and ID.
     */
    @Test
    fun `create draft persists to store`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote())

            val draftId = repository.createDraft(notes)

            val storedDraft = draftStore.getDraft(draftId)
            assertNotNull(storedDraft)
            assertEquals(notes, storedDraft.notes)
        }

    @Test
    fun `create draft persists complete snapshot at stable identity`() =
        runTest(testDispatcher) {
            val draftId = Uuid.random()
            val journalId = Uuid.random()
            val pendingMedia =
                listOf(
                    PendingMediaRecord(
                        blockId = Uuid.random(),
                        mediaType = PendingMediaType.AUDIO,
                        createdAt = Clock.System.now(),
                        filePath = "/recordings/pending.m4a",
                    ),
                )

            val returnedId =
                repository.createDraft(
                    uid = draftId,
                    notes = listOf(createTestTextNote()),
                    pendingMedia = pendingMedia,
                    selectedJournalIds = listOf(journalId),
                )

            assertEquals(draftId, returnedId)
            val stored = assertNotNull(draftStore.getDraft(draftId))
            assertEquals(pendingMedia, stored.pendingMedia)
            assertEquals(listOf(journalId), stored.selectedJournalIds)
        }

    /**
     * Tests updating an existing draft with new notes.
     *
     * Expected behavior:
     * 1. The updateDraft method should return the same UUID as the original draft
     * 2. The draft should be updated with the new notes
     * 3. The updated draft's updatedAt timestamp should be newer than its createdAt timestamp
     */
    @Test
    fun `update draft modifies existing draft`() =
        runTest(testDispatcher) {
            val initialNotes = listOf(createTestTextNote())
            val draftId = repository.createDraft(initialNotes)

            val updatedNotes = listOf(createTestTextNote(), createTestImageNote())
            val returnedId = repository.updateDraft(draftId, updatedNotes)

            assertEquals(draftId, returnedId)

            val result = repository.getDraft(draftId).first()
            assertTrue(result.isSuccess)
            val updatedDraft = result.getOrNull()!!
            assertEquals(2, updatedDraft.notes.size)
            assertTrue(updatedDraft.updatedAt > updatedDraft.createdAt)
        }

    /**
     * Tests error handling when updating a non-existent draft.
     *
     * Expected behavior: When attempting to update a draft that doesn't exist,
     * the repository should throw an IllegalArgumentException.
     */
    @Test
    fun `update draft throws for non existent draft`() =
        runTest(testDispatcher) {
            val nonExistentId = Uuid.random()
            val notes = listOf(createTestTextNote())

            assertFailsWith<IllegalArgumentException> {
                repository.updateDraft(nonExistentId, notes)
            }
        }

    /**
     * Tests that updates to drafts are persisted to the underlying store.
     *
     * Expected behavior: When a draft is updated, the changes should be saved to the draft store
     * and be directly retrievable with the updated notes.
     */
    @Test
    fun `update draft persists changes to store`() =
        runTest(testDispatcher) {
            val initialNotes = listOf(createTestTextNote())
            val draftId = repository.createDraft(initialNotes)

            val updatedNotes = listOf(createTestImageNote())
            repository.updateDraft(draftId, updatedNotes)

            val storedDraft = draftStore.getDraft(draftId)
            assertNotNull(storedDraft)
            assertEquals(1, storedDraft.notes.size)
            assertTrue(storedDraft.notes.first() is JournalNote.Image)
        }

    @Test
    fun `update draft replaces complete snapshot`() =
        runTest(testDispatcher) {
            val draftId = repository.createDraft(listOf(createTestTextNote()))
            val journalId = Uuid.random()
            val pendingMedia =
                listOf(
                    PendingMediaRecord(
                        blockId = Uuid.random(),
                        mediaType = PendingMediaType.AUDIO,
                        createdAt = Clock.System.now(),
                    ),
                )

            repository.updateDraft(
                uid = draftId,
                notes = listOf(createTestImageNote()),
                pendingMedia = pendingMedia,
                selectedJournalIds = listOf(journalId),
            )

            val stored = assertNotNull(draftStore.getDraft(draftId))
            assertEquals(pendingMedia, stored.pendingMedia)
            assertEquals(listOf(journalId), stored.selectedJournalIds)
        }

    @Test
    fun `delete draft removes from repository`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote())
            val draftId = repository.createDraft(notes)

            repository.deleteDraft(draftId)

            val drafts = repository.getDrafts().first()
            assertTrue(drafts.isEmpty())

            val result = repository.getDraft(draftId).first()
            assertTrue(result.isFailure)
        }

    @Test
    fun `delete draft removes from store`() =
        runTest(testDispatcher) {
            val notes = listOf(createTestTextNote())
            val draftId = repository.createDraft(notes)

            repository.deleteDraft(draftId)

            val storedDraft = draftStore.getDraft(draftId)
            assertNull(storedDraft)
        }

    @Test
    fun `delete draft handles non existent draft`() =
        runTest(testDispatcher) {
            val nonExistentId = Uuid.random()

            // Should not throw an exception
            repository.deleteDraft(nonExistentId)

            val drafts = repository.getDrafts().first()
            assertTrue(drafts.isEmpty())
        }

    @Test
    fun `initialization loads existing drafts`() =
        runTest(testDispatcher) {
            // Pre-populate the store
            val existingDraft =
                EntryDraft(
                    id = Uuid.random(),
                    notes = listOf(createTestTextNote()),
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                )
            draftStore.saveDraft(existingDraft)

            // Create a new repository instance to test initialization
            val newRepository =
                OfflineFirstEntryDraftRepository(
                    draftStore = draftStore,
                    coroutineScope = CoroutineScope(testDispatcher),
                )

            val drafts = newRepository.getDrafts().first()
            assertEquals(1, drafts.size)
            assertEquals(existingDraft.id, drafts.first().id)
        }

    @Test
    fun `initialization in already cancelled scope fails instead of leaving collectors suspended`() =
        runTest {
            val owner = Job()
            owner.cancel(CancellationException("repository owner already cancelled"))
            val repository =
                OfflineFirstEntryDraftRepository(
                    draftStore = FakeLocalEntryDraftStore(),
                    coroutineScope = CoroutineScope(owner + StandardTestDispatcher(testScheduler)),
                )

            val failure =
                runCatching {
                    withTimeout(100) {
                        repository.getDrafts().first()
                    }
                }.exceptionOrNull()

            assertNotNull(failure)
            assertFalse(
                failure is TimeoutCancellationException,
                "A cancelled owner must fail the initialization barrier instead of hanging collectors",
            )
        }

    @Test
    fun `initialization cannot overwrite draft created while storage load is pending`() =
        runTest {
            val delayedStore = DelayedInitialLoadStore()
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repository =
                OfflineFirstEntryDraftRepository(
                    draftStore = delayedStore,
                    coroutineScope = CoroutineScope(dispatcher),
                )
            runCurrent()
            assertTrue(delayedStore.loadStarted.isCompleted)

            val draftId = Uuid.random()
            val creation =
                async(dispatcher) {
                    repository.createDraft(
                        uid = draftId,
                        notes = listOf(createTestTextNote()),
                    )
                }
            runCurrent()

            delayedStore.releaseLoad.complete(Unit)
            advanceUntilIdle()

            assertEquals(draftId, creation.await())
            assertEquals(listOf(draftId), repository.getDrafts().first().map { it.id })
            assertNotNull(delayedStore.getDraft(draftId))
        }

    @Test
    fun `get draft waits for storage initialization before reporting missing`() =
        runTest {
            val existingDraft =
                EntryDraft(
                    id = Uuid.random(),
                    notes = listOf(createTestTextNote()),
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                )
            val delayedStore = DelayedInitialLoadStore(listOf(existingDraft))
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repository =
                OfflineFirstEntryDraftRepository(
                    draftStore = delayedStore,
                    coroutineScope = CoroutineScope(dispatcher),
                )
            runCurrent()

            val result = async(dispatcher) { repository.getDraft(existingDraft.id).first() }
            runCurrent()

            assertFalse(result.isCompleted)
            delayedStore.releaseLoad.complete(Unit)
            advanceUntilIdle()

            assertEquals(existingDraft, result.await().getOrThrow())
        }

    @Test
    fun `field mutations before initialization use stored draft`() =
        runTest {
            val existingDraft =
                EntryDraft(
                    id = Uuid.random(),
                    notes = listOf(createTestTextNote()),
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                )
            val delayedStore = DelayedInitialLoadStore(listOf(existingDraft))
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repository =
                OfflineFirstEntryDraftRepository(
                    draftStore = delayedStore,
                    coroutineScope = CoroutineScope(dispatcher),
                )
            val pendingMedia =
                listOf(
                    PendingMediaRecord(
                        blockId = Uuid.random(),
                        mediaType = PendingMediaType.AUDIO,
                        createdAt = Clock.System.now(),
                        filePath = "/recordings/before-init.m4a",
                    ),
                )
            val selectedJournalIds = listOf(Uuid.random())

            repository.setPendingMedia(existingDraft.id, pendingMedia)
            repository.setSelectedJournalIds(existingDraft.id, selectedJournalIds)

            val stored = assertNotNull(delayedStore.getDraft(existingDraft.id))
            assertEquals(pendingMedia, stored.pendingMedia)
            assertEquals(selectedJournalIds, stored.selectedJournalIds)

            delayedStore.releaseLoad.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun `expired cleanup before initialization uses stored drafts`() =
        runTest {
            val storedDraft =
                EntryDraft(
                    id = Uuid.random(),
                    notes = listOf(createTestTextNote()),
                    createdAt = Clock.System.now() - 8.days,
                    updatedAt = Clock.System.now() - 8.days,
                )
            val store = FakeLocalEntryDraftStore()
            store.saveDraft(storedDraft)
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repository =
                OfflineFirstEntryDraftRepository(
                    draftStore = store,
                    coroutineScope = CoroutineScope(dispatcher),
                )

            val deleted = repository.deleteExpiredDrafts(maxAge = 7.days)

            assertEquals(1, deleted)
            assertNull(store.getDraft(storedDraft.id))
            advanceUntilIdle()
            assertTrue(repository.getDrafts().first().isEmpty())
        }

    @Test
    fun `create draft with empty notes works`() =
        runTest(testDispatcher) {
            val emptyNotes = emptyList<JournalNote>()

            val draftId = repository.createDraft(emptyNotes)

            assertNotNull(draftId)
            val drafts = repository.getDrafts().first()
            assertEquals(1, drafts.size)
            assertTrue(drafts.first().notes.isEmpty())
        }

    @Test
    fun `multiple operations maintain consistency`() =
        runTest(testDispatcher) {
            // Create multiple drafts
            val draft1Id = repository.createDraft(listOf(createTestTextNote()))
            val draft2Id = repository.createDraft(listOf(createTestImageNote()))
            val draft3Id = repository.createDraft(listOf(createTestTextNote(), createTestImageNote()))

            // Verify all drafts exist
            val allDrafts = repository.getDrafts().first()
            assertEquals(3, allDrafts.size)

            // Update one draft
            repository.updateDraft(draft2Id, listOf(createTestTextNote()))

            // Delete one draft
            repository.deleteDraft(draft1Id)

            // Verify final state
            val finalDrafts = repository.getDrafts().first()
            assertEquals(2, finalDrafts.size)

            val remainingIds = finalDrafts.map { it.id }.toSet()
            assertTrue(draft2Id in remainingIds)
            assertTrue(draft3Id in remainingIds)
            assertTrue(draft1Id !in remainingIds)
        }

    /**
     * Creates a test text note with random UUID and test content.
     * Used as a helper method for tests that need text note instances.
     */
    private fun createTestTextNote() =
        JournalNote.Text(
            uid = Uuid.random(),
            content = "Test text content",
            creationTimestamp = Clock.System.now(),
            lastUpdated = Clock.System.now(),
        )

    /**
     * Creates a test image note with random UUID and test media reference.
     * Used as a helper method for tests that need image note instances.
     */
    private fun createTestImageNote() =
        JournalNote.Image(
            uid = Uuid.random(),
            mediaRef = "test-image.jpg",
            creationTimestamp = Clock.System.now(),
            lastUpdated = Clock.System.now(),
        )
}

private class DelayedInitialLoadStore(
    initialDrafts: List<EntryDraft> = emptyList(),
) : LocalEntryDraftStore {
    private val drafts = initialDrafts.associateByTo(mutableMapOf()) { it.id }
    val loadStarted = CompletableDeferred<Unit>()
    val releaseLoad = CompletableDeferred<Unit>()

    override suspend fun saveDraft(draft: EntryDraft) {
        drafts[draft.id] = draft
    }

    override suspend fun getDraft(id: Uuid): EntryDraft? = drafts[id]

    override suspend fun getAllDrafts(): List<EntryDraft> {
        val snapshot = drafts.values.toList()
        loadStarted.complete(Unit)
        releaseLoad.await()
        return snapshot
    }

    override suspend fun deleteDraft(id: Uuid): Boolean = drafts.remove(id) != null

    override suspend fun clearAllDrafts() {
        drafts.clear()
    }
}
