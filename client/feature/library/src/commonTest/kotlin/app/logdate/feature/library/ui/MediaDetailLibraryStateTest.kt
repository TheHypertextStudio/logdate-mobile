package app.logdate.feature.library.ui

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.shared.model.Journal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Tests journal cross-referencing and presenter/viewer library state for [MediaDetailViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailLibraryStateTest : MediaDetailTestBase() {
    @Test
    fun `cross references populated from journals`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            val noteId = Uuid.random()
            val journalId = Uuid.random()
            val now = Instant.fromEpochMilliseconds(1710000000000)
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/1",
                        timestamp = now,
                    ),
                ),
            )

            val notes =
                listOf(
                    JournalNote.Image(
                        uid = noteId,
                        creationTimestamp = now,
                        lastUpdated = now,
                        mediaRef = "content://media/external/images/1",
                    ),
                )

            contentRepository.setJournalsForContent(
                noteId,
                listOf(
                    Journal(
                        id = journalId,
                        title = "Trip to Paris",
                        created = now,
                        lastUpdated = now,
                    ),
                ),
            )

            val repository = FakeJournalNotesRepository(notes)
            val viewModel =
                MediaDetailViewModel(
                    mediaId,
                    repository,
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<MediaDetailUiState.ImageContent>(state)
            assertEquals(1, state.journals.size)
            assertEquals("Trip to Paris", state.journals[0].title)
            assertEquals(journalId, state.journals[0].id)
            collectJob.cancel()
        }

    @Test
    fun `matching notes use newest location and deduplicate journals`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            val olderNoteId = Uuid.random()
            val newerNoteId = Uuid.random()
            val sharedJournalId = Uuid.random()
            val secondJournalId = Uuid.random()
            val olderTime = Instant.fromEpochMilliseconds(1710000000000)
            val newerTime = Instant.fromEpochMilliseconds(1710100000000)
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/shared",
                        timestamp = newerTime,
                    ),
                ),
            )

            val notes =
                listOf(
                    JournalNote.Image(
                        uid = olderNoteId,
                        creationTimestamp = olderTime,
                        lastUpdated = olderTime,
                        mediaRef = "content://media/external/images/shared",
                        location =
                            NoteLocation(
                                coordinates = NoteCoordinates(latitude = 10.0, longitude = 10.0),
                            ),
                    ),
                    JournalNote.Image(
                        uid = newerNoteId,
                        creationTimestamp = newerTime,
                        lastUpdated = newerTime,
                        mediaRef = "content://media/external/images/shared",
                        location =
                            NoteLocation(
                                coordinates = NoteCoordinates(latitude = 20.0, longitude = 20.0),
                            ),
                    ),
                )

            contentRepository.setJournalsForContent(
                olderNoteId,
                listOf(
                    Journal(
                        id = sharedJournalId,
                        title = "Shared journal",
                        created = olderTime,
                        lastUpdated = olderTime,
                    ),
                ),
            )
            contentRepository.setJournalsForContent(
                newerNoteId,
                listOf(
                    Journal(
                        id = sharedJournalId,
                        title = "Shared journal",
                        created = newerTime,
                        lastUpdated = newerTime,
                    ),
                    Journal(
                        id = secondJournalId,
                        title = "Second journal",
                        created = newerTime,
                        lastUpdated = newerTime,
                    ),
                ),
            )

            val viewModel =
                MediaDetailViewModel(
                    mediaId,
                    FakeJournalNotesRepository(notes),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<MediaDetailUiState.ImageContent>(state)
            assertEquals(20.0, state.location?.coordinates?.latitude)
            assertEquals(2, state.journals.size)
            assertEquals(listOf("Shared journal", "Second journal"), state.journals.map { it.title })
            collectJob.cancel()
        }

    @Test
    fun `presenter state uses visible library media list`() =
        runTest(testDispatcher) {
            val olderMediaId = Uuid.random()
            val currentMediaId = Uuid.random()
            val newerMediaId = Uuid.random()
            val noteOnlyId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = olderMediaId,
                        uri = "content://media/external/images/old",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                    IndexedMedia.Image(
                        uid = currentMediaId,
                        uri = "content://media/external/images/current",
                        timestamp = Instant.fromEpochMilliseconds(1710100000000),
                    ),
                    IndexedMedia.Video(
                        uid = newerMediaId,
                        uri = "content://media/external/video/new",
                        timestamp = Instant.fromEpochMilliseconds(1710200000000),
                        duration = 12.seconds,
                    ),
                ),
            )
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = noteOnlyId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710050000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710050000000),
                        mediaRef = "content://media/external/images/note-only-presenter",
                    ),
                )

            val viewModel =
                MediaDetailViewModel(
                    currentMediaId,
                    FakeJournalNotesRepository(notes),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )

            val stateJob = launch { viewModel.uiState.collect {} }
            val presenterJob = launch { viewModel.presenterState.collect {} }
            advanceUntilIdle()

            val presenterState = viewModel.presenterState.value
            assertEquals(4, presenterState.totalItems)
            assertEquals(1, presenterState.currentIndex)
            assertEquals(
                listOf(newerMediaId, currentMediaId, noteOnlyId, olderMediaId),
                presenterState.mediaItems.map { it.uid },
            )
            assertEquals(true, presenterState.mediaItems.first().isVideo)
            presenterJob.cancel()
            stateJob.cancel()
        }

    @Test
    fun `viewer state uses visible library media list`() =
        runTest(testDispatcher) {
            val currentMediaId = Uuid.random()
            val newestMediaId = Uuid.random()
            val noteOnlyId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = currentMediaId,
                        uri = "content://media/external/images/current",
                        timestamp = Instant.fromEpochMilliseconds(1710100000000),
                    ),
                    IndexedMedia.Image(
                        uid = newestMediaId,
                        uri = "content://media/external/images/newest",
                        timestamp = Instant.fromEpochMilliseconds(1710200000000),
                    ),
                ),
            )
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = noteOnlyId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710150000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710150000000),
                        mediaRef = "content://media/external/images/note-only",
                    ),
                )
            val viewModel =
                MediaDetailViewModel(
                    currentMediaId,
                    FakeJournalNotesRepository(notes),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )

            val stateJob = launch { viewModel.uiState.collect {} }
            val viewerJob = launch { viewModel.viewerState.collect {} }
            advanceUntilIdle()

            val viewerState = viewModel.viewerState.value
            assertEquals(3, viewerState.totalItems)
            assertEquals(2, viewerState.currentIndex)
            assertEquals(
                listOf(newestMediaId, noteOnlyId, currentMediaId),
                viewerState.mediaItems.map { it.uid },
            )
            viewerJob.cancel()
            stateJob.cancel()
        }

    @Test
    fun `select media updates current content and indexes`() =
        runTest(testDispatcher) {
            val firstMediaId = Uuid.random()
            val secondMediaId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = firstMediaId,
                        uri = "content://media/external/images/first",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                    IndexedMedia.Image(
                        uid = secondMediaId,
                        uri = "content://media/external/images/second",
                        timestamp = Instant.fromEpochMilliseconds(1710100000000),
                    ),
                ),
            )
            val viewModel =
                MediaDetailViewModel(
                    firstMediaId,
                    FakeJournalNotesRepository(emptyList()),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )

            val stateJob = launch { viewModel.uiState.collect {} }
            val viewerJob = launch { viewModel.viewerState.collect {} }
            val presenterJob = launch { viewModel.presenterState.collect {} }
            advanceUntilIdle()

            viewModel.selectMedia(0)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertIs<MediaDetailUiState.ImageContent>(state)
            assertEquals(secondMediaId, state.mediaId)
            assertEquals("content://media/external/images/second", state.mediaRef)
            assertEquals(0, viewModel.viewerState.value.currentIndex)
            assertEquals(0, viewModel.presenterState.value.currentIndex)
            presenterJob.cancel()
            viewerJob.cancel()
            stateJob.cancel()
        }
}
