package app.logdate.feature.editor.ui.scenes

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
import app.logdate.feature.editor.ui.editor.EntryEditorViewModel
import app.logdate.feature.editor.ui.editor.TestCanonicalOwnerProvider
import app.logdate.feature.editor.ui.editor.TestDeviceIdProvider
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
import kotlinx.coroutines.CoroutineScope

/** The real editor view model over in-memory repositories, for driving the production editor UI. */
internal fun productionEditorViewModel(scope: CoroutineScope): EntryEditorViewModel {
    val notes = FakeJournalNotesRepository()
    val content = FakeJournalContentRepository()
    val drafts = FakeEntryDraftRepository()
    val locationProvider = FakeClientLocationProvider()
    val locationHistory = FakeLocationHistoryRepository()
    val retry =
        LocationRetryWorker(
            locationProvider = locationProvider,
            locationHistoryRepository = locationHistory,
            coroutineScope = scope,
        )
    val logLocation = LogLocationUseCase(locationProvider, FakeActivityTimelineRepository())
    val logCurrentLocation =
        LogCurrentLocationUseCase(
            locationProvider = locationProvider,
            locationHistoryRepository = locationHistory,
            locationRetryWorker = retry,
            canonicalOwnerProvider = TestCanonicalOwnerProvider(),
            deviceIdProvider = TestDeviceIdProvider(),
        )
    val addNote =
        AddNoteUseCase(
            repository = notes,
            journalContentRepository = content,
            logLocationUseCase = logLocation,
            logCurrentLocationUseCase = logCurrentLocation,
            settingsRepository = FakeLocationTrackingSettingsRepository(),
            mediaManager = FakeMediaManager(),
        )
    val deleteDraft = DeleteEntryDraftUseCase(drafts, notes)
    return EntryEditorViewModel(
        observeEditorData =
            ObserveEditorDataUseCase(
                fetchTodayNotes = FetchTodayNotesUseCase(notes),
                getCurrentUserJournals = GetCurrentUserJournalsUseCase(FakeJournalRepository()),
                fetchMostRecentDraft = FetchMostRecentDraftUseCase(drafts),
                getAllDrafts = GetAllDraftsUseCase(drafts),
            ),
        saveEntryUseCase = SaveEntryUseCase(addNoteUseCase = addNote, deleteEntryDraft = deleteDraft),
        draftManager =
            DraftManager(
                updateEntryDraft = UpdateEntryDraftUseCase(drafts),
                createEntryDraft = CreateEntryDraftUseCase(drafts),
                fetchEntryDraft = FetchEntryDraftUseCase(drafts),
                deleteEntryDraft = deleteDraft,
                deleteAllDraftsUseCase = DeleteAllDraftsUseCase(drafts),
                cleanupExpiredDraftsUseCase = CleanupExpiredDraftsUseCase(drafts),
            ),
        contentLoader =
            ContentLoader(
                fetchEntryUseCase = FetchEntryUseCase(notes),
                getDefaultSelectedJournals = GetDefaultSelectedJournalsUseCase(notes, content),
            ),
    )
}
