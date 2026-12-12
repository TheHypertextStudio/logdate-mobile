package app.logdate.wear.sync

import app.cash.turbine.test
import app.logdate.client.database.dao.HealthSnapshotDao
import app.logdate.client.media.storage.AndroidMediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.sync.SyncErrorType
import app.logdate.client.sync.datalayer.AssociationDataMapper
import app.logdate.client.sync.datalayer.AudioFileDigest
import app.logdate.client.sync.datalayer.HealthSnapshotDataMapper
import app.logdate.client.sync.datalayer.JournalDataMapper
import app.logdate.client.sync.datalayer.NoteAckPayload
import app.logdate.client.sync.datalayer.NoteDataMapper
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.metadata.PendingUpload
import app.logdate.client.sync.metadata.SyncDeadLetterRecord
import app.logdate.client.sync.metadata.SyncDeadLetterStore
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.client.sync.metadata.SyncRetryScheduleStore
import app.logdate.client.sync.metadata.UploadScope
import app.logdate.shared.model.Journal
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Tests for [WearDataLayerSyncManager], the orchestrator of data consistency between the
 * Wear OS client and the companion mobile application.
 *
 * This suite validates the management of the sync outbox, the prioritization of different
 * entity types (Notes, Journals, etc.), and the sophisticated retry logic required to
 * maintain a reliable "offline-first" experience. It ensures that both metadata updates
 * and binary asset transfers are correctly tracked and marked as synchronized.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WearDataLayerSyncManagerTest {
    private lateinit var dataLayerClient: WearDataLayerClient
    private lateinit var syncMetadataService: SyncMetadataService
    private lateinit var retryScheduleStore: SyncRetryScheduleStore
    private lateinit var deadLetterStore: SyncDeadLetterStore
    private lateinit var notesRepository: JournalNotesRepository
    private lateinit var journalRepository: JournalRepository
    private lateinit var healthSnapshotDao: HealthSnapshotDao
    private lateinit var noteDataMapper: NoteDataMapper
    private lateinit var journalDataMapper: JournalDataMapper
    private lateinit var associationDataMapper: AssociationDataMapper
    private lateinit var healthSnapshotDataMapper: HealthSnapshotDataMapper
    private lateinit var syncManager: WearDataLayerSyncManager

    private val fixedTime = Instant.fromEpochMilliseconds(1_700_000_000_000)
    private val noteId = Uuid.parse("550e8400-e29b-41d4-a716-446655440000")

    /**
     * Digests audio on the calling thread. The default [FileAudioDigester] switches to [Dispatchers.IO],
     * a real thread the test scheduler does not wait for, so `runCurrent()` can return while a sync is
     * still reading the file and has not yet reached the Data Layer.
     */
    private val audioDigester = FileAudioDigester(ioDispatcher = Dispatchers.Unconfined)

    private val pendingCount = MutableStateFlow(0)
    private val deadLetters = MutableStateFlow<List<SyncDeadLetterRecord>>(emptyList())
    private val phone = MutableStateFlow<ReachablePhone?>(ReachablePhone("Pixel 9"))

    private val textNote =
        JournalNote.Text(
            uid = noteId,
            creationTimestamp = fixedTime,
            lastUpdated = fixedTime,
            content = "Hello from watch",
        )

    private val audioNote =
        JournalNote.Audio(
            uid = noteId,
            creationTimestamp = fixedTime,
            lastUpdated = fixedTime,
            mediaRef = "/storage/audio/recording.aac",
            durationMs = 4200,
        )

    private val audioNoteWithLocation =
        JournalNote.Audio(
            uid = noteId,
            creationTimestamp = fixedTime,
            lastUpdated = fixedTime,
            mediaRef = "/storage/audio/recording_with_loc.aac",
            durationMs = 10000,
            location =
                NoteLocation(
                    coordinates = NoteCoordinates(latitude = 37.7749, longitude = -122.4194),
                ),
        )

    @Before
    fun setUp() {
        dataLayerClient = mockk(relaxed = true)
        syncMetadataService = mockk(relaxed = true)
        retryScheduleStore = mockk(relaxed = true)
        deadLetterStore = mockk(relaxed = true)
        notesRepository = mockk(relaxed = true)
        journalRepository = mockk(relaxed = true)
        healthSnapshotDao = mockk(relaxed = true)
        noteDataMapper = NoteDataMapper()
        journalDataMapper = JournalDataMapper()
        associationDataMapper = AssociationDataMapper()
        healthSnapshotDataMapper = HealthSnapshotDataMapper()

        coEvery { dataLayerClient.isPhoneConnected(any()) } returns true
        coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns true
        coEvery { dataLayerClient.deleteOwnDataItem(any()) } returns true
        coEvery { dataLayerClient.sendFile(any(), any()) } returns true
        every { syncMetadataService.observePendingCount() } returns pendingCount
        every { deadLetterStore.observe() } returns deadLetters
        coEvery { syncMetadataService.getLastSyncTime(EntityType.NOTE) } returns null
        coEvery { syncMetadataService.getPendingUploads(EntityType.JOURNAL) } returns emptyList()
        coEvery { syncMetadataService.getPendingUploads(EntityType.ASSOCIATION) } returns emptyList()
        coEvery { syncMetadataService.getPendingUploads(EntityType.MEDIA) } returns emptyList()
        coEvery { healthSnapshotDao.getAfter(any()) } returns emptyList()
        coEvery { retryScheduleStore.nextAttemptAt(any(), any()) } returns null
        coEvery { deadLetterStore.list() } returns emptyList()
        coEvery { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) } returns true
        coEvery { syncMetadataService.incrementRetryIfCurrent(any(), any()) } returns true

        syncManager =
            WearDataLayerSyncManager(
                dataLayerClient = dataLayerClient,
                syncMetadataService = syncMetadataService,
                retryScheduleStore = retryScheduleStore,
                deadLetterStore = deadLetterStore,
                notesRepository = notesRepository,
                journalRepository = journalRepository,
                healthSnapshotDao = healthSnapshotDao,
                noteDataMapper = noteDataMapper,
                journalDataMapper = journalDataMapper,
                associationDataMapper = associationDataMapper,
                healthSnapshotDataMapper = healthSnapshotDataMapper,
                mediaFiles = MediaFileResolver(AndroidMediaDirectories(createTempDirectory().toFile())),
                phoneReachability = PhoneReachability { phone },
                scope = CoroutineScope(UnconfinedTestDispatcher()),
                audioDigester = audioDigester,
            )
    }

    private fun fixedClockSyncManager(): WearDataLayerSyncManager =
        WearDataLayerSyncManager(
            dataLayerClient = dataLayerClient,
            syncMetadataService = syncMetadataService,
            retryScheduleStore = retryScheduleStore,
            deadLetterStore = deadLetterStore,
            notesRepository = notesRepository,
            journalRepository = journalRepository,
            healthSnapshotDao = healthSnapshotDao,
            noteDataMapper = noteDataMapper,
            journalDataMapper = journalDataMapper,
            associationDataMapper = associationDataMapper,
            healthSnapshotDataMapper = healthSnapshotDataMapper,
            mediaFiles = MediaFileResolver(AndroidMediaDirectories(createTempDirectory().toFile())),
            phoneReachability = PhoneReachability { phone },
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            audioDigester = audioDigester,
            clock =
                object : Clock {
                    override fun now(): Instant = fixedTime
                },
        )

    // =======================================================================
    // getSyncStatus
    // =======================================================================

    @Test
    fun `sync status reports enabled when phone connected`() =
        runTest {
            coEvery { dataLayerClient.isPhoneConnected(any()) } returns true
            coEvery { syncMetadataService.getPendingCount() } returns 0

            val status = syncManager.getSyncStatus()

            assertTrue(status.isEnabled)
        }

    @Test
    fun `sync status reports disabled when phone not connected`() =
        runTest {
            coEvery { dataLayerClient.isPhoneConnected(any()) } returns false
            coEvery { syncMetadataService.getPendingCount() } returns 0

            val status = syncManager.getSyncStatus()

            assertFalse(status.isEnabled)
        }

    @Test
    fun `sync status reports pending upload count`() =
        runTest {
            coEvery { syncMetadataService.getPendingCount() } returns 5

            val status = syncManager.getSyncStatus()

            assertEquals(5, status.pendingUploads)
        }

    @Test
    fun `sync status reports not syncing when idle`() =
        runTest {
            coEvery { syncMetadataService.getPendingCount() } returns 0

            val status = syncManager.getSyncStatus()

            assertFalse(status.isSyncing)
        }

    @Test
    fun `sync status has no errors initially`() =
        runTest {
            coEvery { syncMetadataService.getPendingCount() } returns 0

            val status = syncManager.getSyncStatus()

            assertFalse(status.hasErrors)
            assertNull(status.lastError)
        }

    // =======================================================================
    // uploadPendingChanges -- text notes
    // =======================================================================

    @Test
    fun `upload sends pending text note via data layer`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertEquals(1, result.uploadedItems)
            coVerify {
                dataLayerClient.putDataItem(
                    NoteDataMapper.notePath(noteId),
                    any(),
                    any(),
                )
            }
        }

    @Test
    fun `upload marks note as synced after successful put`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            syncManager.uploadPendingChanges()

            coVerify {
                syncMetadataService.settleIfCurrent(
                    EntityType.NOTE,
                    match { it.entityId == noteId.toString() },
                    any(),
                    any(),
                )
            }
        }

    @Test
    fun `upload handles multiple pending notes`() =
        runTest {
            val noteId2 = Uuid.parse("660e8400-e29b-41d4-a716-446655440000")
            val note2 =
                JournalNote.Text(
                    uid = noteId2,
                    creationTimestamp = fixedTime,
                    lastUpdated = fixedTime,
                    content = "Second note",
                )

            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                    PendingUpload(noteId2.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { notesRepository.getNoteById(noteId2) } returns note2

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertEquals(2, result.uploadedItems)
        }

    @Test
    fun `upload sends UPDATE as data item put`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.UPDATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertEquals(1, result.uploadedItems)
            coVerify { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) }
        }

    @Test
    fun `upload does not send file for text notes`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.sendFile(any(), any()) }
        }

    // =======================================================================
    // uploadPendingChanges -- audio notes (the critical watch→phone path)
    // =======================================================================

    @Test
    fun `upload sends audio note metadata via data item`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            syncManager.uploadPendingChanges()

            coVerify { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) }
        }

    @Test
    fun `upload sends audio file via channel`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            syncManager.uploadPendingChanges()

            coVerify { dataLayerClient.sendFile(any(), audioNote.mediaRef) }
        }

    @Test
    fun `upload fails for audio note when file transfer fails`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { dataLayerClient.sendFile(any(), any()) } returns false

            val result = syncManager.uploadPendingChanges()

            assertFalse(result.success)
            assertEquals(0, result.uploadedItems)
            coVerify {
                syncMetadataService.incrementRetryIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() })
            }
            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
        }

    @Test
    fun `upload leaves an audio note pending until the phone acknowledges it`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertEquals(0, result.uploadedItems)
            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
        }

    @Test
    fun `upload holds off resending an unacknowledged audio note for the acknowledgement window`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            fixedClockSyncManager().uploadPendingChanges()

            coVerify {
                retryScheduleStore.setNextAttemptAt(
                    EntityType.NOTE,
                    noteId.toString(),
                    fixedTime.toEpochMilliseconds() + WearDataLayerSyncManager.ACK_TIMEOUT_MS,
                )
            }
        }

    @Test
    fun `upload skips an audio note still inside its acknowledgement window`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE, retryCount = 1),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { retryScheduleStore.nextAttemptAt(EntityType.NOTE, noteId.toString()) } returns
                fixedTime.toEpochMilliseconds() + 1

            fixedClockSyncManager().uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.putDataItem(any(), any(), any()) }
            coVerify(exactly = 0) { dataLayerClient.sendFile(any(), any()) }
        }

    @Test
    fun `upload resends an unacknowledged audio note once the window has passed`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE, retryCount = 1),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { retryScheduleStore.nextAttemptAt(EntityType.NOTE, noteId.toString()) } returns
                fixedTime.toEpochMilliseconds()

            fixedClockSyncManager().uploadPendingChanges()

            coVerify(exactly = 1) { dataLayerClient.sendFile(any(), audioNote.mediaRef) }
        }

    @Test
    fun `upload stamps each audio send so the phone sees a changed data item`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            val sentData = mutableListOf<Map<String, String>>()
            coEvery { dataLayerClient.putDataItem(any(), capture(sentData), any()) } returns true

            fixedClockSyncManager().uploadPendingChanges()

            assertEquals(
                fixedTime.toEpochMilliseconds().toString(),
                sentData.single()[WearDataLayerSyncManager.KEY_SENT_AT],
            )
        }

    @Test
    fun `successful audio sends do not exhaust the failure budget while awaiting acknowledgement`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(
                        noteId.toString(),
                        PendingOperation.CREATE,
                        retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS - 1,
                    ),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertTrue(result.errors.isEmpty())
            coVerify(exactly = 0) { syncMetadataService.incrementRetryIfCurrent(any(), any()) }
            coVerify(exactly = 0) { deadLetterStore.add(any()) }
        }

    @Test
    fun `a removed note is announced to the phone at its delete path`() =
        runTest {
            val sent = mutableListOf<Pair<String, Map<String, String>>>()
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } answers {
                sent += firstArg<String>() to secondArg<Map<String, String>>()
                true
            }

            syncManager.notifyRemoved(noteId)

            assertEquals(NoteDataMapper.noteDeletePath(noteId), sent.single().first)
            assertEquals(noteId.toString(), sent.single().second[NoteDataMapper.KEY_UID])
        }

    @Test
    fun `a removed note is announced even when the phone is not connected`() =
        runTest {
            coEvery { dataLayerClient.isPhoneConnected(any()) } returns false

            syncManager.notifyRemoved(noteId)

            coVerify(exactly = 1) { dataLayerClient.putDataItem(NoteDataMapper.noteDeletePath(noteId), any(), any()) }
        }

    @Test
    fun `a removal that cannot be put does not throw`() =
        runTest {
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            syncManager.notifyRemoved(noteId)
        }

    @Test
    fun `overlapping syncs run one after the other so the audio is not sent twice at once`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            val sendStarted = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            coEvery { dataLayerClient.sendFile(any(), any()) } coAnswers {
                sendStarted.complete(Unit)
                gate.await()
                true
            }

            val first = async { syncManager.fullSync() }
            sendStarted.await()
            val second = async { syncManager.fullSync() }
            runCurrent()

            coVerify(exactly = 1) { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) }
            coVerify(exactly = 1) { dataLayerClient.sendFile(any(), any()) }
            gate.complete(Unit)
            first.await()
            second.await()
            coVerify(exactly = 2) { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) }
            coVerify(exactly = 2) { dataLayerClient.sendFile(any(), any()) }
        }

    @Test
    fun `an acknowledgement of the version the watch has clears the note`() =
        runTest {
            givenQueuedNote(PendingOperation.CREATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            syncManager.uploadPendingChanges()
            coEvery { deadLetterStore.list() } returns listOf(deadLetter())

            syncManager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds()))

            coVerify {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
            }
            coVerify { retryScheduleStore.clear(EntityType.NOTE, noteId.toString()) }
            coVerify { deadLetterStore.remove("NOTE:$noteId") }
        }

    @Test
    fun `an acknowledgement of an older version leaves a newer change queued`() =
        runTest {
            givenQueuedNote(PendingOperation.UPDATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote.copy(lastUpdated = fixedTime + 5.seconds)

            syncManager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds()))

            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
        }

    @Test
    fun `an unversioned acknowledgement without a captured delivery cannot clear a note`() =
        runTest {
            givenQueuedNote(PendingOperation.CREATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote.copy(lastUpdated = fixedTime + 5.seconds)

            syncManager.onNoteAcknowledged(noteId, null)

            coVerify(exactly = 0) {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
            }
        }

    @Test
    fun `an acknowledgement never clears a queued removal`() =
        runTest {
            givenQueuedNote(PendingOperation.DELETE)

            syncManager.onNoteAcknowledged(noteId, null)

            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
        }

    @Test
    fun `an acknowledgement that arrives during an upload waits for the upload's own bookkeeping`() =
        runTest {
            givenQueuedNote(PendingOperation.CREATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            val gate = CompletableDeferred<Unit>()
            coEvery { dataLayerClient.sendFile(any(), any()) } coAnswers {
                gate.await()
                true
            }
            val manager = fixedClockSyncManager()

            val upload = async { manager.uploadPendingChanges() }
            runCurrent()
            val ack = async { manager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds())) }
            runCurrent()

            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
            gate.complete(Unit)
            upload.await()
            ack.await()
            coVerifyOrder {
                retryScheduleStore.setNextAttemptAt(
                    EntityType.NOTE,
                    noteId.toString(),
                    fixedTime.toEpochMilliseconds() + WearDataLayerSyncManager.ACK_TIMEOUT_MS,
                )
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
                retryScheduleStore.clear(EntityType.NOTE, noteId.toString())
            }
        }

    private fun givenQueuedNote(operation: PendingOperation) {
        coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
            listOf(PendingUpload(noteId.toString(), operation))
    }

    @Test
    fun `upload fails for audio note when metadata put fails`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            val result = syncManager.uploadPendingChanges()

            assertFalse(result.success)
            assertEquals(0, result.uploadedItems)
        }

    @Test
    fun `upload does not attempt file transfer when metadata put fails`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.sendFile(any(), any()) }
        }

    @Test
    fun `upload sends audio file at correct channel path`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            syncManager.uploadPendingChanges()

            val expectedPath = "${NoteDataMapper.notePath(noteId)}/audio"
            coVerify { dataLayerClient.sendFile(expectedPath, audioNote.mediaRef) }
        }

    @Test
    fun `upload sends audio note with location metadata`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNoteWithLocation

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            coVerify { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) }
            coVerify { dataLayerClient.sendFile(any(), audioNoteWithLocation.mediaRef) }
        }

    @Test
    fun `upload handles mix of text and audio notes`() =
        runTest {
            val textId = Uuid.parse("110e8400-e29b-41d4-a716-446655440000")
            val audioId = Uuid.parse("220e8400-e29b-41d4-a716-446655440000")
            val textNote =
                JournalNote.Text(
                    uid = textId,
                    creationTimestamp = fixedTime,
                    lastUpdated = fixedTime,
                    content = "text",
                )
            val audioNote =
                JournalNote.Audio(
                    uid = audioId,
                    creationTimestamp = fixedTime,
                    lastUpdated = fixedTime,
                    mediaRef = "/audio.aac",
                    durationMs = 3000,
                )

            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(textId.toString(), PendingOperation.CREATE),
                    PendingUpload(audioId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(textId) } returns textNote
            coEvery { notesRepository.getNoteById(audioId) } returns audioNote

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            // The text note is delivered; the audio note waits for the phone's acknowledgement
            assertEquals(1, result.uploadedItems)
            // File sent only for audio, not text
            coVerify(exactly = 1) { dataLayerClient.sendFile(any(), any()) }
            coVerify(exactly = 2) { dataLayerClient.putDataItem(any(), any(), any()) }
        }

    // =======================================================================
    // uploadPendingChanges -- delete operations
    // =======================================================================

    @Test
    fun `upload sends delete signal for deleted notes`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.DELETE),
                )

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            coVerify { dataLayerClient.putDataItem(NoteDataMapper.noteDeletePath(noteId), any(), any()) }
        }

    @Test
    fun `delete upload does not look up note from repository`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.DELETE),
                )

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { notesRepository.getNoteById(any()) }
        }

    @Test
    fun `delete upload does not send file`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.DELETE),
                )

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.sendFile(any(), any()) }
        }

    @Test
    fun `delete upload marks as synced on success`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.DELETE),
                )

            syncManager.uploadPendingChanges()

            coVerify {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
            }
        }

    // =======================================================================
    // uploadPendingChanges -- error handling
    // =======================================================================

    @Test
    fun `upload returns error when phone not connected`() =
        runTest {
            coEvery { dataLayerClient.isPhoneConnected(any()) } returns false
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )

            val result = syncManager.uploadPendingChanges()

            assertFalse(result.success)
            assertTrue(result.errors.isNotEmpty())
            assertEquals(SyncErrorType.NETWORK_ERROR, result.errors.first().type)
        }

    @Test
    fun `upload does not attempt any puts when phone not connected`() =
        runTest {
            coEvery { dataLayerClient.isPhoneConnected(any()) } returns false

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.putDataItem(any(), any(), any()) }
            coVerify(exactly = 0) { dataLayerClient.sendFile(any(), any()) }
        }

    @Test
    fun `upload returns success with zero items when nothing pending`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns emptyList()

            val result = syncManager.uploadPendingChanges()

            assertTrue(result.success)
            assertEquals(0, result.uploadedItems)
        }

    @Test
    fun `upload increments retry count on individual note failure`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            syncManager.uploadPendingChanges()

            coVerify {
                syncMetadataService.incrementRetryIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() })
            }
        }

    @Test
    fun `upload skips note when not found in repository`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns null

            val result = syncManager.uploadPendingChanges()

            assertFalse(result.success)
            assertEquals(0, result.uploadedItems)
            coVerify(exactly = 0) { dataLayerClient.putDataItem(any(), any(), any()) }
        }

    @Test
    fun `upload retains the pending operation for missing notes`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns null

            syncManager.uploadPendingChanges()

            // Missing local data must remain visible for recovery.
            coVerify(exactly = 0) {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
            }
        }

    @Test
    fun `upload continues processing after one note fails`() =
        runTest {
            val noteId2 = Uuid.parse("660e8400-e29b-41d4-a716-446655440000")
            val note2 =
                JournalNote.Text(
                    uid = noteId2,
                    creationTimestamp = fixedTime,
                    lastUpdated = fixedTime,
                    content = "ok",
                )

            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                    PendingUpload(noteId2.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { notesRepository.getNoteById(noteId2) } returns note2
            // First put fails, second succeeds
            coEvery { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), any()) } returns false
            coEvery { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId2), any(), any()) } returns true

            val result = syncManager.uploadPendingChanges()

            // One succeeded, one failed
            assertEquals(1, result.uploadedItems)
            assertEquals(1, result.errors.size)
        }

    @Test
    fun `upload handles invalid uuid in pending upload gracefully`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload("not-a-valid-uuid", PendingOperation.CREATE),
                )

            val result = syncManager.uploadPendingChanges()

            // Should skip, not crash
            assertFalse(result.success)
            assertEquals(0, result.uploadedItems)
        }

    // =======================================================================
    // syncContent delegates to upload
    // =======================================================================

    @Test
    fun `syncContent uploads pending notes`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            val result = syncManager.syncContent()

            assertTrue(result.success)
            coVerify { dataLayerClient.putDataItem(any(), any(), any()) }
        }

    // =======================================================================
    // fullSync
    // =======================================================================

    @Test
    fun `fullSync uploads all pending entity types`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(any()) } returns emptyList()

            val result = syncManager.fullSync()

            assertTrue(result.success)
            coVerify { syncMetadataService.getPendingUploads(EntityType.NOTE) }
        }

    // =======================================================================
    // sync (non-blocking)
    // =======================================================================

    @Test
    fun `sync does not throw`() {
        syncManager.sync(startNow = false)
        syncManager.sync(startNow = true)
    }

    // =======================================================================
    // downloadRemoteChanges
    // =======================================================================

    @Test
    fun `downloadRemoteChanges returns success`() =
        runTest {
            val result = syncManager.downloadRemoteChanges()

            assertTrue(result.success)
        }

    // =======================================================================
    // Last sync time tracking
    // =======================================================================

    @Test
    fun `sync status includes last sync time after upload`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { syncMetadataService.getLastSyncTime(any()) } returns fixedTime
            coEvery { syncMetadataService.getPendingCount() } returns 0

            syncManager.uploadPendingChanges()
            val status = syncManager.getSyncStatus()

            assertNotNull(status.lastSyncTime)
        }

    @Test
    fun `upload result includes last sync time`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            val result = syncManager.uploadPendingChanges()

            assertNotNull(result.lastSyncTime)
        }

    // =======================================================================
    // Data integrity: serialized data map contains correct note data
    // =======================================================================

    @Test
    fun `uploaded data map can be deserialized back to original note`() =
        runTest {
            val capturedMaps = mutableListOf<Map<String, String>>()
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(noteId.toString(), PendingOperation.CREATE),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { dataLayerClient.putDataItem(any(), capture(capturedMaps), any()) } returns true

            syncManager.uploadPendingChanges()

            assertTrue(capturedMaps.isNotEmpty())
            val restoredNote = noteDataMapper.fromDataMap(capturedMaps.first())
            assertEquals(audioNote, restoredNote)
        }

    // =======================================================================
    // Delivery urgency
    // =======================================================================

    @Test
    fun `notes go to the phone urgently`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            syncManager.uploadPendingChanges()

            coVerify(exactly = 1) { dataLayerClient.putDataItem(NoteDataMapper.notePath(noteId), any(), true) }
        }

    @Test
    fun `note removals go to the phone urgently`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.DELETE))

            syncManager.uploadPendingChanges()
            syncManager.notifyRemoved(noteId)

            coVerify(exactly = 2) { dataLayerClient.putDataItem(NoteDataMapper.noteDeletePath(noteId), any(), true) }
        }

    @Test
    fun `journals go to the phone with the Data Layer's usual batching`() =
        runTest {
            val journalId = Uuid.parse("770e8400-e29b-41d4-a716-446655440000")
            coEvery { syncMetadataService.getPendingUploads(EntityType.JOURNAL) } returns
                listOf(PendingUpload(journalId.toString(), PendingOperation.CREATE))
            coEvery { journalRepository.getJournalById(journalId) } returns Journal(id = journalId, title = "Walks")

            syncManager.syncJournals()

            coVerify(exactly = 1) {
                dataLayerClient.putDataItem(JournalDataMapper.journalPath(journalId), any(), false)
            }
        }

    // =======================================================================
    // Audio digests
    // =======================================================================

    @Test
    fun `an audio note tells the phone the size and SHA-256 of its file`() =
        runTest {
            val file = File.createTempFile("watch-recording", ".m4a").apply { writeText("abc") }
            try {
                coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                    listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
                coEvery { notesRepository.getNoteById(noteId) } returns audioNote.copy(mediaRef = file.absolutePath)
                val sentData = mutableListOf<Map<String, String>>()
                coEvery { dataLayerClient.putDataItem(any(), capture(sentData), any()) } returns true

                syncManager.uploadPendingChanges()

                assertEquals(
                    AudioFileDigest(
                        sizeBytes = 3,
                        sha256Hex = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                    ),
                    NoteDataMapper.audioDigest(sentData.single()),
                )
            } finally {
                file.delete()
            }
        }

    @Test
    fun `an audio note whose file cannot be read goes without a digest`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            val sentData = mutableListOf<Map<String, String>>()
            coEvery { dataLayerClient.putDataItem(any(), capture(sentData), any()) } returns true

            syncManager.uploadPendingChanges()

            assertNull(NoteDataMapper.audioDigest(sentData.single()))
        }

    // =======================================================================
    // Items that fail repeatedly
    // =======================================================================

    @Test
    fun `an item that fails repeatedly stays queued behind its retained failure`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(
                        noteId.toString(),
                        PendingOperation.CREATE,
                        retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS - 1,
                    ),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            fixedClockSyncManager().uploadPendingChanges()

            coVerify { deadLetterStore.add(match { it.id == "NOTE:$noteId" && it.entityId == noteId.toString() }) }
            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
            coVerify(exactly = 0) { syncMetadataService.markAsSynced(any(), any(), any(), any()) }
            coVerify { retryScheduleStore.clear(EntityType.NOTE, noteId.toString()) }
        }

    @Test
    fun `a set-aside operation is named by its operation id, as on the phone`() =
        runTest {
            val scope = UploadScope(ownerId = "owner", serverOrigin = "https://logdate.example")
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(
                        noteId.toString(),
                        PendingOperation.CREATE,
                        retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS - 1,
                        scope = scope,
                        operationId = "operation-1",
                    ),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false

            syncManager.uploadPendingChanges()

            coVerify {
                deadLetterStore
                    .add(match { it.id == "operation-1" && it.operationId == "operation-1" && it.scope == scope })
            }
        }

    @Test
    fun `a failed attempt at an operation a newer change replaced is not counted`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(
                        noteId.toString(),
                        PendingOperation.CREATE,
                        retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS - 1,
                    ),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { dataLayerClient.putDataItem(any(), any(), any()) } returns false
            coEvery { syncMetadataService.incrementRetryIfCurrent(any(), any()) } returns false

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { deadLetterStore.add(any()) }
            coVerify(exactly = 0) { retryScheduleStore.setNextAttemptAt(any(), any(), any()) }
        }

    @Test
    fun `a delivered note settles only the operation that was sent`() =
        runTest {
            val pending = PendingUpload(noteId.toString(), PendingOperation.CREATE, operationId = "operation-1")
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns listOf(pending)
            coEvery { notesRepository.getNoteById(noteId) } returns textNote

            syncManager.uploadPendingChanges()

            coVerify { syncMetadataService.settleIfCurrent(EntityType.NOTE, pending, any(), 1L) }
            coVerify(exactly = 0) { syncMetadataService.markAsSynced(any(), any(), any(), any()) }
        }

    @Test
    fun `a retained failure prevents automatic attempts until explicitly retried`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(
                    PendingUpload(
                        noteId.toString(),
                        PendingOperation.CREATE,
                        retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS,
                    ),
                )
            coEvery { notesRepository.getNoteById(noteId) } returns textNote
            coEvery { deadLetterStore.list() } returns listOf(deadLetter())

            syncManager.uploadPendingChanges()

            coVerify(exactly = 0) { dataLayerClient.putDataItem(any(), any(), any()) }
            coVerify(exactly = 0) { deadLetterStore.remove(any()) }
        }

    @Test
    fun `discarding a set-aside item takes it out of the outbox`() =
        runTest {
            val pending = PendingUpload(noteId.toString(), PendingOperation.CREATE)
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns listOf(pending)
            coEvery { deadLetterStore.list() } returns listOf(deadLetter())

            syncManager.discardDeadLetter("NOTE:$noteId")

            coVerify { syncMetadataService.settleIfCurrent(EntityType.NOTE, pending, any(), 0L) }
            coVerify { retryScheduleStore.clear(EntityType.NOTE, noteId.toString()) }
            coVerify { deadLetterStore.remove("NOTE:$noteId") }
        }

    @Test
    fun `discarding leaves a change made after the item was set aside queued`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE, operationId = "operation-2"))
            coEvery { deadLetterStore.list() } returns
                listOf(deadLetter().copy(id = "operation-1", operationId = "operation-1"))

            syncManager.discardDeadLetter("operation-1")

            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
            coVerify { deadLetterStore.remove("operation-1") }
        }

    @Test
    fun `retrying a set-aside item makes it due now`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
            coEvery { deadLetterStore.list() } returns listOf(deadLetter())

            syncManager.retryDeadLetter("NOTE:$noteId")

            coVerify { retryScheduleStore.clear(EntityType.NOTE, noteId.toString()) }
            coVerify { deadLetterStore.remove("NOTE:$noteId") }
            coVerify(exactly = 0) { syncMetadataService.enqueuePending(any(), any(), any()) }
        }

    @Test
    fun `retrying an old issue cannot recreate an operation no longer queued`() =
        runTest {
            coEvery { deadLetterStore.list() } returns listOf(deadLetter())

            syncManager.retryDeadLetter("NOTE:$noteId")

            coVerify(exactly = 0) { syncMetadataService.enqueuePending(any(), any(), any()) }
            coVerify(exactly = 0) { deadLetterStore.remove(any()) }
        }

    @Test
    fun `an acknowledgement for a note that is not queued changes nothing`() =
        runTest {
            syncManager.onNoteAcknowledged(noteId, null)

            coVerify(exactly = 0) { syncMetadataService.settleIfCurrent(any(), any(), any(), any()) }
            coVerify(exactly = 0) { syncMetadataService.markAsSynced(any(), any(), any(), any()) }
        }

    private fun deadLetter(): SyncDeadLetterRecord =
        SyncDeadLetterRecord(
            id = "NOTE:$noteId",
            entityType = EntityType.NOTE.name,
            entityId = noteId.toString(),
            operation = PendingOperation.CREATE.name,
            retryCount = WearDataLayerSyncManager.MAX_RETRY_ATTEMPTS,
            lastError = "Failed to sync note $noteId",
            failedAt = fixedTime.toEpochMilliseconds(),
        )

    // =======================================================================
    // Live status
    // =======================================================================

    @Test
    fun `status follows the outbox, set-aside items and the phone without polling`() =
        runTest {
            val manager = statusManager(backgroundScope)

            manager.syncStatusFlow.test {
                assertFalse(awaitItem().isEnabled)
                assertTrue(awaitItem().isEnabled)

                pendingCount.value = 2
                assertEquals(2, awaitItem().pendingUploads)

                phone.value = null
                assertFalse(awaitItem().isEnabled)

                deadLetters.value = listOf(deadLetter())
                assertTrue(awaitItem().hasErrors)
            }
            coVerify(exactly = 0) { dataLayerClient.isPhoneConnected(any()) }
            coVerify(exactly = 0) { syncMetadataService.getPendingCount() }
        }

    @Test
    fun `status shows a run while it is in progress`() =
        runTest {
            coEvery { syncMetadataService.getPendingUploads(EntityType.NOTE) } returns
                listOf(PendingUpload(noteId.toString(), PendingOperation.CREATE))
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            val gate = CompletableDeferred<Unit>()
            coEvery { dataLayerClient.sendFile(any(), any()) } coAnswers {
                gate.await()
                true
            }
            val manager = statusManager(backgroundScope)

            manager.syncStatusFlow.test {
                awaitItem()
                assertFalse(awaitItem().isSyncing)

                val run = async { manager.fullSync() }
                assertTrue(awaitItem().isSyncing)

                gate.complete(Unit)
                run.await()
                assertFalse(awaitItem().isSyncing)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun statusManager(scope: CoroutineScope): WearDataLayerSyncManager =
        WearDataLayerSyncManager(
            dataLayerClient = dataLayerClient,
            syncMetadataService = syncMetadataService,
            retryScheduleStore = retryScheduleStore,
            deadLetterStore = deadLetterStore,
            notesRepository = notesRepository,
            journalRepository = journalRepository,
            healthSnapshotDao = healthSnapshotDao,
            noteDataMapper = noteDataMapper,
            journalDataMapper = journalDataMapper,
            associationDataMapper = associationDataMapper,
            healthSnapshotDataMapper = healthSnapshotDataMapper,
            mediaFiles = MediaFileResolver(AndroidMediaDirectories(createTempDirectory().toFile())),
            phoneReachability = PhoneReachability { phone },
            scope = scope,
            audioDigester = audioDigester,
        )

    // =======================================================================
    // Data item cleanup
    // =======================================================================

    @Test
    fun `a confirmed note's data item is deleted after the confirmation is recorded`() =
        runTest {
            givenQueuedNote(PendingOperation.CREATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote

            syncManager.uploadPendingChanges()
            syncManager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds()))

            coVerifyOrder {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
                dataLayerClient.deleteOwnDataItem(NoteDataMapper.notePath(noteId))
            }
        }

    @Test
    fun `a confirmation of an older version leaves the newer data item in place`() =
        runTest {
            givenQueuedNote(PendingOperation.UPDATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote.copy(lastUpdated = fixedTime + 5.seconds)

            syncManager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds()))

            coVerify(exactly = 0) { dataLayerClient.deleteOwnDataItem(any()) }
        }

    @Test
    fun `a data item that cannot be deleted leaves the confirmation applied`() =
        runTest {
            givenQueuedNote(PendingOperation.CREATE)
            coEvery { notesRepository.getNoteById(noteId) } returns audioNote
            coEvery { dataLayerClient.deleteOwnDataItem(any()) } returns false

            syncManager.uploadPendingChanges()
            syncManager.onNoteAcknowledged(noteId, NoteAckPayload(fixedTime.toEpochMilliseconds()))

            coVerify(exactly = 1) {
                syncMetadataService
                    .settleIfCurrent(EntityType.NOTE, match { it.entityId == noteId.toString() }, any(), any())
            }
            coVerify(exactly = 1) { dataLayerClient.deleteOwnDataItem(NoteDataMapper.notePath(noteId)) }
        }
}
