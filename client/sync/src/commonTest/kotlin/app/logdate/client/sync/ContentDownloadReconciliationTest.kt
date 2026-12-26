package app.logdate.client.sync

import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaPayload
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.sync.cloud.ContentChange
import app.logdate.client.sync.cloud.ContentChangesResponse
import app.logdate.client.sync.cloud.ContentDeletion
import app.logdate.client.sync.cloud.DefaultCloudAssociationDataSource
import app.logdate.client.sync.cloud.DefaultCloudContentDataSource
import app.logdate.client.sync.cloud.DefaultCloudDraftDataSource
import app.logdate.client.sync.cloud.DefaultCloudJournalDataSource
import app.logdate.client.sync.cloud.DefaultCloudMediaDataSource
import app.logdate.client.sync.conflict.KeyValueSyncConflictStore
import app.logdate.client.sync.conflict.SyncConflictRecord
import app.logdate.client.sync.conflict.SyncConflictStore
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.InMemoryFirstSyncEnqueueStore
import app.logdate.client.sync.metadata.InMemoryIdentityRecoveryNeededStore
import app.logdate.client.sync.metadata.InMemoryLastSyncErrorStore
import app.logdate.client.sync.metadata.InMemoryUnreadableCloudRecordStore
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.test.FailingJournalNotesRepository
import app.logdate.client.sync.test.FakeJournalContentRepository
import app.logdate.client.sync.test.FakeJournalNotesRepository
import app.logdate.client.sync.test.FakeJournalRepository
import app.logdate.client.sync.test.InMemoryMediaSyncRefStore
import app.logdate.client.sync.test.InMemorySyncConflictStore
import app.logdate.client.sync.test.InMemorySyncDeadLetterStore
import app.logdate.client.sync.test.InMemorySyncRetryScheduleStore
import app.logdate.client.sync.test.fakeAccountRepository
import app.logdate.client.sync.test.fakeCloudApiClient
import app.logdate.client.sync.test.fakeDataUsagePolicy
import app.logdate.client.sync.test.fakeSessionStorage
import app.logdate.client.sync.test.fakeSyncMetadataService
import app.logdate.client.sync.test.lastWriteWinsResolver
import app.logdate.client.sync.test.testSyncTransactionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class ContentDownloadReconciliationTest {
    @Test
    fun `download retains pending content edit before applying deletion`() =
        runTest {
            val mockApiClient = fakeCloudApiClient()
            val mockNotesRepository = FakeJournalNotesRepository()
            val mockJournalRepository = FakeJournalRepository()
            val mockJournalContentRepository = FakeJournalContentRepository()
            val syncMetadataService = fakeSyncMetadataService()
            val recoveryStorage = InMemoryKeyValueStorage()
            val conflictStore =
                preservingStore(recoveryStorage) { record ->
                    val snapshot = assertNotNull(record.deletedEdit?.note)
                    assertEquals(snapshot, mockNotesRepository.getNoteById(snapshot.uid), "Snapshot must be saved before original deletion")
                    assertTrue(
                        syncMetadataService
                            .getPendingUploads(EntityType.NOTE)
                            .any { it.entityId == record.entityId && it.operation != PendingOperation.DELETE },
                        "The edit must still be pending when its recovery snapshot is saved",
                    )
                }

            val localNote = mockNotesRepository.addTestNote("Local pending note")
            syncMetadataService.addPending(localNote.uid, EntityType.NOTE)

            mockApiClient.getContentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes = emptyList(),
                        deletions =
                            listOf(
                                ContentDeletion(
                                    id = localNote.uid.toString(),
                                    deletedAt = Clock.System.now().toEpochMilliseconds(),
                                ),
                            ),
                        lastTimestamp = Clock.System.now().toEpochMilliseconds(),
                    ),
                )

            val syncManager =
                DefaultSyncManager(
                    lastErrorStore = InMemoryLastSyncErrorStore(),
                    firstSyncEnqueueStore = InMemoryFirstSyncEnqueueStore(),
                    identityRecoveryNeededStore = InMemoryIdentityRecoveryNeededStore(),
                    unreadableCloudRecordStore = InMemoryUnreadableCloudRecordStore(),
                    syncRouteStore = InMemorySyncRouteStore(),
                    cloudContentDataSource = DefaultCloudContentDataSource(mockApiClient),
                    cloudJournalDataSource = DefaultCloudJournalDataSource(mockApiClient),
                    cloudAssociationDataSource = DefaultCloudAssociationDataSource(mockApiClient),
                    cloudMediaDataSource = DefaultCloudMediaDataSource(mockApiClient),
                    cloudDraftDataSource = DefaultCloudDraftDataSource(mockApiClient),
                    cloudAccountRepository = fakeAccountRepository(),
                    sessionStorage = fakeSessionStorage(),
                    mediaManager = InMemoryMediaManager(),
                    mediaSyncRefStore = InMemoryMediaSyncRefStore(),
                    journalRepository = mockJournalRepository,
                    journalNotesRepository = mockNotesRepository,
                    journalContentRepository = mockJournalContentRepository,
                    journalConflictResolver = lastWriteWinsResolver(),
                    noteConflictResolver = lastWriteWinsResolver(),
                    conflictStore = conflictStore,
                    deadLetterStore = InMemorySyncDeadLetterStore(),
                    retryScheduleStore = InMemorySyncRetryScheduleStore(),
                    syncMetadataService = syncMetadataService,
                    transactionManager = testSyncTransactionManager(),
                    dataUsagePolicy = fakeDataUsagePolicy(),
                )

            val result = syncManager.downloadRemoteChanges()
            val remainingNotes = mockNotesRepository.allNotesObserved.first()

            assertTrue(result.success, "Preservation and deletion should both succeed")
            assertFalse(remainingNotes.any { it.uid == localNote.uid }, "Original deleted ID must be removed")
            val retained = KeyValueSyncConflictStore(recoveryStorage).list().single()
            assertEquals("DELETION_CONFLICT", retained.reason)
            assertEquals(localNote, retained.deletedEdit?.note, "A fresh store must recover the complete local edit")
            assertTrue(syncMetadataService.getPendingUploads(EntityType.NOTE).isEmpty(), "The rejected edit must stop uploading")
            assertEquals(1, result.conflictsResolved, "The preserved edit must be visible as one recovery conflict")
        }

    @Test
    fun `download retains later note edit before applying deletion`() =
        runTest {
            val mockApiClient = fakeCloudApiClient()
            val mockNotesRepository = FakeJournalNotesRepository()
            val mockJournalRepository = FakeJournalRepository()
            val mockJournalContentRepository = FakeJournalContentRepository()
            val syncMetadataService = fakeSyncMetadataService()
            val recoveryStorage = InMemoryKeyValueStorage()
            val conflictStore =
                preservingStore(recoveryStorage) { record ->
                    val snapshot = assertNotNull(record.deletedEdit?.note)
                    assertEquals(snapshot, mockNotesRepository.getNoteById(snapshot.uid), "Snapshot must be saved before original deletion")
                    assertTrue(
                        syncMetadataService
                            .getPendingUploads(EntityType.NOTE)
                            .any { it.entityId == record.entityId && it.operation != PendingOperation.DELETE },
                        "The edit must still be pending when its recovery snapshot is saved",
                    )
                }

            val syncManager =
                DefaultSyncManager(
                    lastErrorStore = InMemoryLastSyncErrorStore(),
                    firstSyncEnqueueStore = InMemoryFirstSyncEnqueueStore(),
                    identityRecoveryNeededStore = InMemoryIdentityRecoveryNeededStore(),
                    unreadableCloudRecordStore = InMemoryUnreadableCloudRecordStore(),
                    syncRouteStore = InMemorySyncRouteStore(),
                    cloudContentDataSource = DefaultCloudContentDataSource(mockApiClient),
                    cloudJournalDataSource = DefaultCloudJournalDataSource(mockApiClient),
                    cloudAssociationDataSource = DefaultCloudAssociationDataSource(mockApiClient),
                    cloudMediaDataSource = DefaultCloudMediaDataSource(mockApiClient),
                    cloudDraftDataSource = DefaultCloudDraftDataSource(mockApiClient),
                    cloudAccountRepository = fakeAccountRepository(),
                    sessionStorage = fakeSessionStorage(),
                    mediaManager = InMemoryMediaManager(),
                    mediaSyncRefStore = InMemoryMediaSyncRefStore(),
                    journalRepository = mockJournalRepository,
                    journalNotesRepository = mockNotesRepository,
                    journalContentRepository = mockJournalContentRepository,
                    journalConflictResolver = lastWriteWinsResolver(),
                    noteConflictResolver = lastWriteWinsResolver(),
                    conflictStore = conflictStore,
                    deadLetterStore = InMemorySyncDeadLetterStore(),
                    retryScheduleStore = InMemorySyncRetryScheduleStore(),
                    syncMetadataService = syncMetadataService,
                    transactionManager = testSyncTransactionManager(),
                    dataUsagePolicy = fakeDataUsagePolicy(),
                )

            mockApiClient.getContentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes = emptyList(),
                        deletions = emptyList(),
                        lastTimestamp = Clock.System.now().toEpochMilliseconds(),
                    ),
                )
            val firstResult = syncManager.downloadRemoteChanges()
            assertTrue(firstResult.success, "Initial download should succeed")

            val lastSyncTime = syncManager.getSyncStatus().lastSyncTime
            assertNotNull(lastSyncTime, "Sync should record last sync time")

            val localNote =
                JournalNote.Text(
                    uid = Uuid.random(),
                    creationTimestamp = lastSyncTime,
                    lastUpdated = lastSyncTime.plus(1.seconds),
                    content = "Local update after sync",
                )
            mockNotesRepository.create(localNote)
            syncMetadataService.addPending(localNote.uid, EntityType.NOTE)

            mockApiClient.getContentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes = emptyList(),
                        deletions =
                            listOf(
                                ContentDeletion(
                                    id = localNote.uid.toString(),
                                    deletedAt = Clock.System.now().toEpochMilliseconds(),
                                ),
                            ),
                        lastTimestamp = Clock.System.now().toEpochMilliseconds(),
                    ),
                )

            val result = syncManager.downloadRemoteChanges()
            val remainingNotes = mockNotesRepository.allNotesObserved.first()

            assertTrue(result.success, "Preservation and deletion should both succeed")
            assertFalse(remainingNotes.any { it.uid == localNote.uid }, "Original deleted ID must be removed")
            val retained = KeyValueSyncConflictStore(recoveryStorage).list().single()
            assertEquals("DELETION_CONFLICT", retained.reason)
            assertEquals(localNote, retained.deletedEdit?.note, "A fresh store must recover the complete local edit")
            assertTrue(syncMetadataService.getPendingUploads(EntityType.NOTE).isEmpty(), "The rejected edit must stop uploading")
            assertEquals(1, result.conflictsResolved, "The preserved edit must be visible as one recovery conflict")
        }

    @Test
    fun `download does not advance cursor when apply fails`() =
        runTest {
            val mockApiClient = fakeCloudApiClient()
            val syncMetadataService = fakeSyncMetadataService()

            val failingNotesRepository = FailingJournalNotesRepository()
            val mockJournalRepository = FakeJournalRepository()
            val mockJournalContentRepository = FakeJournalContentRepository()

            val remoteNote =
                JournalNote.Text(
                    uid = Uuid.random(),
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                    content = "Remote note",
                )

            val remoteTimestamp = Clock.System.now().toEpochMilliseconds()
            mockApiClient.getContentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes =
                            listOf(
                                ContentChange(
                                    id = remoteNote.uid.toString(),
                                    type = "TEXT",
                                    content = remoteNote.content,
                                    mediaUri = null,
                                    createdAt = remoteNote.creationTimestamp.toEpochMilliseconds(),
                                    lastUpdated = remoteNote.lastUpdated.toEpochMilliseconds(),
                                    serverVersion = 1,
                                ),
                            ),
                        deletions = emptyList(),
                        lastTimestamp = remoteTimestamp,
                    ),
                )

            val syncManager =
                DefaultSyncManager(
                    lastErrorStore = InMemoryLastSyncErrorStore(),
                    firstSyncEnqueueStore = InMemoryFirstSyncEnqueueStore(),
                    identityRecoveryNeededStore = InMemoryIdentityRecoveryNeededStore(),
                    unreadableCloudRecordStore = InMemoryUnreadableCloudRecordStore(),
                    syncRouteStore = InMemorySyncRouteStore(),
                    cloudContentDataSource = DefaultCloudContentDataSource(mockApiClient),
                    cloudJournalDataSource = DefaultCloudJournalDataSource(mockApiClient),
                    cloudAssociationDataSource = DefaultCloudAssociationDataSource(mockApiClient),
                    cloudMediaDataSource = DefaultCloudMediaDataSource(mockApiClient),
                    cloudDraftDataSource = DefaultCloudDraftDataSource(mockApiClient),
                    cloudAccountRepository = fakeAccountRepository(),
                    sessionStorage = fakeSessionStorage(),
                    mediaManager = InMemoryMediaManager(),
                    mediaSyncRefStore = InMemoryMediaSyncRefStore(),
                    journalRepository = mockJournalRepository,
                    journalNotesRepository = failingNotesRepository,
                    journalContentRepository = mockJournalContentRepository,
                    journalConflictResolver = lastWriteWinsResolver(),
                    noteConflictResolver = lastWriteWinsResolver(),
                    conflictStore = InMemorySyncConflictStore(),
                    deadLetterStore = InMemorySyncDeadLetterStore(),
                    retryScheduleStore = InMemorySyncRetryScheduleStore(),
                    syncMetadataService = syncMetadataService,
                    transactionManager = testSyncTransactionManager(),
                    dataUsagePolicy = fakeDataUsagePolicy(),
                )

            val result = syncManager.downloadRemoteChanges()

            assertFalse(result.success, "Download should fail when applying a change throws")
            assertEquals(
                null,
                syncMetadataService.getLastSyncTime(EntityType.NOTE),
                "Cursor should not advance when applying changes fails",
            )

            // Without a durable inbox, every failed record still needs the original feed page.
            repeat(5) { syncManager.downloadRemoteChanges() }
            assertEquals(null, syncMetadataService.getLastSyncTime(EntityType.NOTE))
        }

    @Test
    fun `a server that does not know about descriptions cannot erase one`() =
        runTest {
            assertEquals("Two people on a pier", describedPhotoAfterDownload(remoteAltText = null))
        }

    @Test
    fun `a description cleared on another device is cleared here`() =
        runTest {
            assertEquals("", describedPhotoAfterDownload(remoteAltText = ""))
        }

    private suspend fun describedPhotoAfterDownload(remoteAltText: String?): String? {
        val api = fakeCloudApiClient()
        val notes = FakeJournalNotesRepository()
        val media = InMemoryMediaManager()
        val photo =
            JournalNote.Image(
                uid = Uuid.random(),
                creationTimestamp = Clock.System.now() - 60.seconds,
                lastUpdated = Clock.System.now() - 60.seconds,
                mediaRef = media.saveMedia(MediaPayload("pier.jpg", "image/jpeg", 1, byteArrayOf(1))),
                altText = "Two people on a pier",
                syncVersion = 1,
            )
        notes.create(photo)
        api.getContentChangesResponse =
            Result.success(
                ContentChangesResponse(
                    changes =
                        listOf(
                            ContentChange(
                                id = photo.uid.toString(),
                                type = "IMAGE",
                                mediaUri = photo.mediaRef,
                                createdAt = photo.creationTimestamp.toEpochMilliseconds(),
                                lastUpdated = Clock.System.now().toEpochMilliseconds(),
                                serverVersion = 2,
                                caption = "New caption",
                                altText = remoteAltText,
                            ),
                        ),
                    deletions = emptyList(),
                    lastTimestamp = Clock.System.now().toEpochMilliseconds(),
                ),
            )
        val syncManager =
            DefaultSyncManager(
                lastErrorStore = InMemoryLastSyncErrorStore(),
                firstSyncEnqueueStore = InMemoryFirstSyncEnqueueStore(),
                identityRecoveryNeededStore = InMemoryIdentityRecoveryNeededStore(),
                unreadableCloudRecordStore = InMemoryUnreadableCloudRecordStore(),
                syncRouteStore = InMemorySyncRouteStore(),
                cloudContentDataSource = DefaultCloudContentDataSource(api),
                cloudJournalDataSource = DefaultCloudJournalDataSource(api),
                cloudAssociationDataSource = DefaultCloudAssociationDataSource(api),
                cloudMediaDataSource = DefaultCloudMediaDataSource(api),
                cloudDraftDataSource = DefaultCloudDraftDataSource(api),
                cloudAccountRepository = fakeAccountRepository(),
                sessionStorage = fakeSessionStorage(),
                mediaManager = media,
                mediaSyncRefStore = InMemoryMediaSyncRefStore(),
                journalRepository = FakeJournalRepository(),
                journalNotesRepository = notes,
                journalContentRepository = FakeJournalContentRepository(),
                journalConflictResolver = lastWriteWinsResolver(),
                noteConflictResolver = lastWriteWinsResolver(),
                conflictStore = InMemorySyncConflictStore(),
                deadLetterStore = InMemorySyncDeadLetterStore(),
                retryScheduleStore = InMemorySyncRetryScheduleStore(),
                syncMetadataService = fakeSyncMetadataService(),
                transactionManager = testSyncTransactionManager(),
                dataUsagePolicy = fakeDataUsagePolicy(),
            )

        syncManager.downloadRemoteChanges()

        val downloaded = notes.getNoteById(photo.uid) as? JournalNote.Image
        assertEquals("New caption", downloaded?.caption)
        assertEquals(emptyList(), notes.deletionsFromSync, "An edit from another device is not a deletion")
        return downloaded?.altText
    }

    private fun preservingStore(
        storage: InMemoryKeyValueStorage,
        beforeSave: suspend (SyncConflictRecord) -> Unit,
    ): SyncConflictStore {
        val persisted = KeyValueSyncConflictStore(storage)
        return object : SyncConflictStore by persisted {
            override suspend fun add(record: SyncConflictRecord) {
                beforeSave(record)
                persisted.add(record)
            }
        }
    }
}
