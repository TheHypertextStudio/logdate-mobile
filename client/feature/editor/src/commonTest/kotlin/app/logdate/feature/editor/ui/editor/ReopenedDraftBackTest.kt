package app.logdate.feature.editor.ui.editor

import app.logdate.client.domain.editor.ObserveEditorDataUseCase
import app.logdate.client.domain.editor.SaveEntryUseCase
import app.logdate.client.domain.journals.GetCurrentUserJournalsUseCase
import app.logdate.client.domain.journals.GetDefaultSelectedJournalsUseCase
import app.logdate.client.domain.location.LocationRetryWorker
import app.logdate.client.domain.location.LogCurrentLocationUseCase
import app.logdate.client.domain.notes.AddNoteUseCase
import app.logdate.client.domain.notes.FetchEntryUseCase
import app.logdate.client.domain.notes.FetchTodayNotesUseCase
import app.logdate.client.domain.notes.drafts.CleanupExpiredDraftsUseCase
import app.logdate.client.domain.notes.drafts.CreateEntryDraftUseCase
import app.logdate.client.domain.notes.drafts.DeleteAllDraftsUseCase
import app.logdate.client.domain.notes.drafts.DeleteEntryDraftUseCase
import app.logdate.client.domain.notes.drafts.FetchEntryDraftUseCase
import app.logdate.client.domain.notes.drafts.FetchMostRecentDraftUseCase
import app.logdate.client.domain.notes.drafts.GetAllDraftsUseCase
import app.logdate.client.domain.notes.drafts.UpdateEntryDraftUseCase
import app.logdate.client.domain.world.LogLocationUseCase
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.OpenEntryDrafts
import app.logdate.feature.editor.ui.editor.delegate.ContentLoader
import app.logdate.feature.editor.ui.editor.delegate.DraftManager
import app.logdate.feature.editor.ui.editor.fakes.FakeActivityTimelineRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeClientLocationProvider
import app.logdate.feature.editor.ui.editor.fakes.FakeEntryDraftRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeJournalContentRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeJournalNotesRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeJournalRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeLocationHistoryRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeLocationTrackingSettingsRepository
import app.logdate.feature.editor.ui.editor.fakes.FakeMediaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Back from a draft someone reopened keeps it, so its quietly saved recording is never one tap from deletion. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReopenedDraftBackTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var testScope: TestScope
    private val openDrafts = OpenEntryDrafts()
    private lateinit var viewModel: EntryEditorViewModel
    private lateinit var entryDraftRepository: FakeEntryDraftRepository
    private lateinit var journalNotesRepository: FakeJournalNotesRepository
    private lateinit var journalContentRepository: FakeJournalContentRepository

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        testScope = TestScope(testDispatcher)
        journalNotesRepository = FakeJournalNotesRepository()
        journalContentRepository = FakeJournalContentRepository()
        entryDraftRepository = FakeEntryDraftRepository()
        viewModel = createViewModel()
    }

    private fun createViewModel(): EntryEditorViewModel {
        val journalRepository = FakeJournalRepository()

        val locationProvider = FakeClientLocationProvider()
        val activityTimelineRepository = FakeActivityTimelineRepository()
        val locationHistoryRepository = FakeLocationHistoryRepository()
        val locationRetryWorker =
            LocationRetryWorker(
                locationProvider = locationProvider,
                locationHistoryRepository = locationHistoryRepository,
                coroutineScope = testScope.backgroundScope,
            )
        val logLocationUseCase = LogLocationUseCase(locationProvider, activityTimelineRepository)
        val logCurrentLocationUseCase =
            LogCurrentLocationUseCase(
                locationProvider = locationProvider,
                locationHistoryRepository = locationHistoryRepository,
                locationRetryWorker = locationRetryWorker,
                canonicalOwnerProvider = TestCanonicalOwnerProvider(),
                deviceIdProvider = TestDeviceIdProvider(),
            )
        val mediaManager = FakeMediaManager()

        val addNoteUseCase =
            AddNoteUseCase(
                repository = journalNotesRepository,
                journalContentRepository = journalContentRepository,
                logLocationUseCase = logLocationUseCase,
                logCurrentLocationUseCase = logCurrentLocationUseCase,
                settingsRepository = FakeLocationTrackingSettingsRepository(),
                mediaManager = mediaManager,
            )
        val deleteEntryDraft = DeleteEntryDraftUseCase(entryDraftRepository, journalNotesRepository)

        val observeEditorData =
            ObserveEditorDataUseCase(
                fetchTodayNotes = FetchTodayNotesUseCase(journalNotesRepository),
                getCurrentUserJournals = GetCurrentUserJournalsUseCase(journalRepository),
                fetchMostRecentDraft = FetchMostRecentDraftUseCase(entryDraftRepository),
                getAllDrafts = GetAllDraftsUseCase(entryDraftRepository),
            )
        val saveEntryUseCase =
            SaveEntryUseCase(
                addNoteUseCase = addNoteUseCase,
                deleteEntryDraft = deleteEntryDraft,
            )
        val draftManager =
            DraftManager(
                updateEntryDraft = UpdateEntryDraftUseCase(entryDraftRepository),
                createEntryDraft = CreateEntryDraftUseCase(entryDraftRepository),
                fetchEntryDraft = FetchEntryDraftUseCase(entryDraftRepository),
                deleteEntryDraft = deleteEntryDraft,
                deleteAllDraftsUseCase = DeleteAllDraftsUseCase(entryDraftRepository),
                cleanupExpiredDraftsUseCase = CleanupExpiredDraftsUseCase(entryDraftRepository),
            )
        val contentLoader =
            ContentLoader(
                fetchEntryUseCase = FetchEntryUseCase(journalNotesRepository),
                getDefaultSelectedJournals =
                    GetDefaultSelectedJournalsUseCase(
                        journalNotesRepository,
                        journalContentRepository,
                    ),
            )

        return EntryEditorViewModel(
            observeEditorData = observeEditorData,
            saveEntryUseCase = saveEntryUseCase,
            draftManager = draftManager,
            contentLoader = contentLoader,
            openDrafts = openDrafts,
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun savedDraft(content: String): Uuid {
        val now = Clock.System.now()
        return entryDraftRepository.createDraft(listOf(JournalNote.Text(content = content, creationTimestamp = now, lastUpdated = now)))
    }

    @Test
    fun `back keeps an untouched reopened draft as it was`() =
        testScope.runTest {
            val draftId = savedDraft("Recorded while the phone was locked")
            advanceUntilIdle()

            viewModel.loadDraft(draftId)
            advanceUntilIdle()

            assertTrue(viewModel.keepsReopenedDraftOnBack())
            assertTrue(viewModel.saveAsDraft(viewModel.editorState.value))
            advanceUntilIdle()
            val drafts = entryDraftRepository.getDrafts().first()
            assertEquals(listOf(draftId), drafts.map { it.id })
            assertEquals(
                "Recorded while the phone was locked",
                (drafts.single().notes.single() as JournalNote.Text).content,
            )
        }

    @Test
    fun `a reopened draft counts as open from the moment it is asked for`() =
        testScope.runTest {
            val draftId = savedDraft("Open me")
            advanceUntilIdle()

            viewModel.loadDraft(draftId)
            assertTrue(openDrafts.isOpen(draftId))

            advanceUntilIdle()
            assertTrue(openDrafts.isOpen(draftId))
        }

    @Test
    fun `back keeps edits made to a reopened draft in that draft`() =
        testScope.runTest {
            val draftId = savedDraft("First thought")
            advanceUntilIdle()
            viewModel.loadDraft(draftId)
            advanceUntilIdle()
            val block =
                viewModel.editorState.value.blocks
                    .single() as TextBlockUiState

            viewModel.updateBlock(block.copy(content = "Second thought"))
            advanceUntilIdle()

            assertTrue(viewModel.keepsReopenedDraftOnBack())
            assertTrue(viewModel.saveAsDraft(viewModel.editorState.value))
            advanceUntilIdle()
            val stored = entryDraftRepository.getDraft(draftId).first().getOrThrow()
            assertEquals("Second thought", (stored.notes.single() as JournalNote.Text).content)
        }

    @Test
    fun `back still asks about an emptied reopened draft`() =
        testScope.runTest {
            val draftId = savedDraft("Soon cleared")
            advanceUntilIdle()
            viewModel.loadDraft(draftId)
            advanceUntilIdle()
            val block =
                viewModel.editorState.value.blocks
                    .single() as TextBlockUiState

            viewModel.updateBlock(block.copy(content = ""))
            advanceUntilIdle()

            assertFalse(viewModel.keepsReopenedDraftOnBack())
        }

    @Test
    fun `back still asks about a new entry that autosave made into a draft`() =
        testScope.runTest {
            advanceUntilIdle()
            val block = viewModel.createNewBlock(BlockType.TEXT) as TextBlockUiState
            viewModel.updateBlock(block.copy(content = "Typed just now"))
            advanceUntilIdle()

            val draftId = assertNotNull(viewModel.persistDraft(viewModel.editorState.value))
            advanceUntilIdle()

            assertEquals(DraftState.Active(draftId), viewModel.editorState.value.draftState)
            assertFalse(viewModel.keepsReopenedDraftOnBack())
        }
}
