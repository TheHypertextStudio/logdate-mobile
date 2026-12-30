package app.logdate.feature.library.ui

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.media.ExifMetadata
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Unit tests for [MediaDetailViewModel].
 *
 * Validates content resolution, metadata extraction (EXIF), and location data.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailViewModelTest : MediaDetailTestBase() {
    @Test
    fun `missing media produces error`() =
        runTest(testDispatcher) {
            val repository = FakeJournalNotesRepository(emptyList())
            val mediaId = Uuid.random()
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

            assertIs<MediaDetailUiState.Error>(viewModel.uiState.value)
            collectJob.cancel()
        }

    @Test
    fun `unknown media id does not open an unrelated image`() =
        runTest(testDispatcher) {
            val known = IndexedMedia.Image(Uuid.random(), "content://media/known", Instant.fromEpochMilliseconds(1710000000000))
            indexedMediaRepository.setMedia(listOf(known))
            val viewModel =
                MediaDetailViewModel(
                    Uuid.random(),
                    FakeJournalNotesRepository(emptyList()),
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

            assertIs<MediaDetailUiState.Error>(viewModel.uiState.value)
            collectJob.cancel()
        }

    @Test
    fun `indexed image produces image content without matching note`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                ),
            )
            val repository = FakeJournalNotesRepository(emptyList())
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
            assertEquals("content://media/external/images/1", state.mediaRef)
            assertEquals(mediaId, state.mediaId)
            collectJob.cancel()
        }

    @Test
    fun `note only image still produces image content`() =
        runTest(testDispatcher) {
            val noteId = Uuid.random()
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = noteId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = "content://media/external/images/note-only",
                    ),
                )

            val viewModel =
                MediaDetailViewModel(
                    noteId,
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
            assertEquals(noteId, state.mediaId)
            assertEquals("content://media/external/images/note-only", state.mediaRef)
            collectJob.cancel()
        }

    @Test
    fun `caption search note id opens its indexed image instead of the first image`() =
        runTest(testDispatcher) {
            val timestamp = Instant.fromEpochMilliseconds(1710000000000)
            val first = IndexedMedia.Image(Uuid.random(), "content://media/first", timestamp)
            val target = IndexedMedia.Image(Uuid.random(), "content://media/target", timestamp)
            val targetNote =
                JournalNote.Image(
                    creationTimestamp = timestamp,
                    lastUpdated = timestamp,
                    mediaRef = target.uri,
                    caption = "Find me",
                )
            indexedMediaRepository.setMedia(listOf(first, target))
            val viewModel =
                MediaDetailViewModel(
                    targetNote.uid,
                    FakeJournalNotesRepository(listOf(targetNote)),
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

            val state = assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value)
            assertEquals(target.uri, state.mediaRef)
            assertEquals(target.uid, state.mediaId)
            val viewer = viewModel.viewerState.value
            assertEquals(target.uid, viewer.mediaItems[viewer.currentIndex].uid)
            collectJob.cancel()
        }

    @Test
    fun `note only audio produces audio content with duration`() =
        runTest(testDispatcher) {
            val noteId = Uuid.random()
            val notes =
                listOf(
                    JournalNote.Audio(
                        uid = noteId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = "file:///recording.m4a",
                        durationMs = 8_750,
                    ),
                )
            val viewModel =
                MediaDetailViewModel(
                    noteId,
                    FakeJournalNotesRepository(notes),
                    contentRepository,
                    indexedMediaRepository,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(mapOf(noteId to transcript(noteId, "We saw a heron by the lake."))),
                    sharing,
                    workContext = testDispatcher,
                )

            val collectJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            val state = assertIs<MediaDetailUiState.AudioContent>(viewModel.uiState.value)
            assertEquals(noteId, state.mediaId)
            assertEquals("file:///recording.m4a", state.mediaRef)
            assertEquals(8_750, state.durationMs)
            assertEquals("We saw a heron by the lake.", state.transcript)
            collectJob.cancel()
        }

    @Test
    fun `indexed image uses indexed exif metadata`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/2",
                        timestamp = Instant.fromEpochMilliseconds(1710200000000),
                    ),
                ),
            )
            indexedMediaRepository.setExifMetadata(
                mediaId,
                ExifMetadata(
                    cameraMake = "Fujifilm",
                    cameraModel = "X100V",
                    iso = 400,
                ),
            )

            val viewModel =
                MediaDetailViewModel(
                    mediaId,
                    FakeJournalNotesRepository(emptyList()),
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
            val exif = assertNotNull(state.exif)
            assertEquals("Fujifilm", exif.cameraMake)
            assertEquals("X100V", exif.cameraModel)
            assertEquals(400, exif.iso)
            collectJob.cancel()
        }

    @Test
    fun `indexed video produces video content without matching note`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Video(
                        uid = mediaId,
                        uri = "content://media/external/video/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                        duration = 8.seconds,
                    ),
                ),
            )
            val repository = FakeJournalNotesRepository(emptyList())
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
            assertIs<MediaDetailUiState.VideoContent>(state)
            assertEquals("content://media/external/video/1", state.mediaRef)
            collectJob.cancel()
        }

    @Test
    fun `location data included when present`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            val noteId = Uuid.random()
            val location =
                NoteLocation(
                    coordinates = NoteCoordinates(latitude = 37.7749, longitude = -122.4194),
                )
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                ),
            )
            val notes =
                listOf(
                    JournalNote.Image(
                        uid = noteId,
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        mediaRef = "content://media/external/images/1",
                        location = location,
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
            assertEquals(37.7749, state.location?.coordinates?.latitude)
            collectJob.cancel()
        }

    @Test
    fun `text only notes do not block indexed media`() =
        runTest(testDispatcher) {
            val mediaId = Uuid.random()
            indexedMediaRepository.setMedia(
                listOf(
                    IndexedMedia.Image(
                        uid = mediaId,
                        uri = "content://media/external/images/1",
                        timestamp = Instant.fromEpochMilliseconds(1710000000000),
                    ),
                ),
            )
            val notes =
                listOf(
                    JournalNote.Text(
                        uid = Uuid.random(),
                        creationTimestamp = Instant.fromEpochMilliseconds(1710000000000),
                        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
                        content = "Not a photo",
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

            assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value)
            collectJob.cancel()
        }
}
