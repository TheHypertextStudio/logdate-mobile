package app.logdate.feature.library.ui

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.domain.places.ResolveLocationToPlaceUseCase
import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.PlaceSuggestion
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.media.display.UnavailableRemoteDisplayManager
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.media.ExifMetadata
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.client.sharing.SharingLauncher
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.BakedSticker
import app.logdate.client.stickerkit.StickerBaker
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalContentRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.fakes.fakeCanvas
import app.logdate.feature.library.fakes.fakeLibraryContents
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.library.ui.arrange.LibraryContents
import app.logdate.feature.library.ui.arrange.LibraryKind
import app.logdate.feature.library.ui.arrange.LibraryOrder
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.feature.library.ui.detail.StickerFiles
import app.logdate.feature.postcards.ui.CanvasImageFiles
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.Journal
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Unit tests for [MediaDetailViewModel].
 *
 * Validates the detailed view of media items, including metadata extraction (EXIF),
 * location resolution, and cross-referencing with associated journals.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val contentRepository = FakeJournalContentRepository()
    private val indexedMediaRepository = FakeIndexedMediaRepository()
    private val remoteDisplayManager = UnavailableRemoteDisplayManager()
    private val resolveLocationUseCase =
        ResolveLocationToPlaceUseCase(
            userPlacesRepository =
                object : UserPlacesRepository {
                    override suspend fun getAllPlaces(): List<Place> = emptyList()

                    override fun observeAllPlaces() = kotlinx.coroutines.flow.flowOf(emptyList<Place>())

                    override suspend fun getPlacesNear(
                        latitude: Double,
                        longitude: Double,
                        radiusMeters: Double,
                    ): List<Place> = emptyList()

                    override suspend fun getPlaceById(placeId: String): Place? = null

                    override suspend fun createPlace(place: Place): Result<Place> = Result.success(place)

                    override suspend fun updatePlace(place: Place): Result<Place> = Result.success(place)

                    override suspend fun deletePlace(placeId: String): Result<Unit> = Result.success(Unit)

                    override suspend fun searchPlaces(query: String): List<Place> = emptyList()
                },
            externalPlacesProvider =
                object : app.logdate.client.location.places.ExternalPlacesProvider {
                    override suspend fun searchNearbyPlaces(location: Location): List<PlaceSuggestion> = emptyList()
                },
            reverseGeocodingProvider =
                object : ReverseGeocodingProvider {
                    override suspend fun reverseGeocode(location: Location): GeocodedAddress? = null
                },
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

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

    @Test
    fun `moving between items reuses the loaded library`() =
        runTest(testDispatcher) {
            val (firstMediaId, _) = twoImages()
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
            advanceUntilIdle()
            val loadedItems = viewModel.viewerState.value.mediaItems

            viewModel.selectMedia(0)
            advanceUntilIdle()
            viewModel.selectMedia(1)
            advanceUntilIdle()

            assertSame(loadedItems, viewModel.viewerState.value.mediaItems)
            assertEquals(1, viewModel.viewerState.value.currentIndex)
            stateJob.cancel()
        }

    @Test
    fun `moving on while details still load shows the newly selected item`() =
        runTest(testDispatcher) {
            val (firstMediaId, secondMediaId) = twoImages()
            val slowFirstDetails =
                object : IndexedMediaRepository by indexedMediaRepository {
                    override suspend fun getExifMetadata(uid: Uuid): ExifMetadata? =
                        if (uid == firstMediaId) awaitCancellation() else indexedMediaRepository.getExifMetadata(uid)
                }
            val viewModel =
                MediaDetailViewModel(
                    firstMediaId,
                    FakeJournalNotesRepository(emptyList()),
                    contentRepository,
                    slowFirstDetails,
                    resolveLocationUseCase,
                    remoteDisplayManager,
                    FakeTranscriptionRepository(),
                    sharing,
                    workContext = testDispatcher,
                )
            val stateJob = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()
            assertIs<MediaDetailUiState.Loading>(viewModel.uiState.value)

            viewModel.selectMedia(0)
            advanceUntilIdle()

            assertEquals(secondMediaId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
            stateJob.cancel()
        }

    @Test
    fun `an item chosen in the grid replaces the open one`() =
        runTest(testDispatcher) {
            val (firstId, secondId) = twoImages()
            val viewModel = openedAt(firstId)
            advanceUntilIdle()

            viewModel.show(secondId)
            advanceUntilIdle()

            assertEquals(secondId, viewModel.shownId.value)
            assertEquals(secondId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `an item chosen before the library loads is the one that opens`() =
        runTest(testDispatcher) {
            val (firstId, secondId) = twoImages()
            val viewModel = openedAt(firstId)

            viewModel.show(secondId)
            advanceUntilIdle()

            assertEquals(secondId, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `the next item is the one beside it in the grid`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)

            fun photo(
                hour: Int,
                place: String,
            ) = JournalNote.Image(
                creationTimestamp = time + hour.hours,
                lastUpdated = time,
                mediaRef = "$place-$hour",
                location = NoteLocation(place = NotePlace(Uuid.random(), place)),
            )
            val photos = listOf(photo(0, "Beach"), photo(1, "Home"), photo(2, "Beach"))
            val page = JournalNote.Handwriting(creationTimestamp = time, lastUpdated = time, document = HandwritingDocument())
            val notes = FakeJournalNotesRepository(photos + page)
            val grid = fakeLibraryContents(notes)
            grid.arrangement.arrangeBy(LibraryOrder.Place)
            grid.arrangement.show(LibraryKind.Photo)
            val viewModel = openedAt(photos[2].uid, notes, grid)
            advanceUntilIdle()

            assertEquals(
                listOf(photos[2], photos[0], photos[1]).map { it.uid },
                viewModel.viewerState.value.mediaItems
                    .map { it.uid },
            )

            // The grid no longer has this one, so it is found among everything.
            viewModel.show(page.uid)
            advanceUntilIdle()
            assertEquals(page.uid, assertIs<MediaDetailUiState.HandwritingContent>(viewModel.uiState.value).mediaId)
            assertEquals(4, viewModel.viewerState.value.totalItems)
        }

    @Test
    fun `paging goes past postcards and carousels`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)
            val photos =
                listOf(0, 2).map { hour ->
                    JournalNote.Image(creationTimestamp = time + hour.hours, lastUpdated = time, mediaRef = "photo-$hour")
                }
            val notes = FakeJournalNotesRepository(photos)
            val grid = fakeLibraryContents(notes, canvases = flowOf(listOf(fakeCanvas(time + 1.hours))))
            val viewModel = openedAt(photos[1].uid, notes, grid)
            advanceUntilIdle()

            assertEquals(
                listOf(photos[1], photos[0]).map { it.uid },
                viewModel.viewerState.value.mediaItems
                    .map { it.uid },
            )
        }

    @Test
    fun `a sticker opens and leads to its photo even while the grid shows only stickers`() =
        runTest(testDispatcher) {
            val time = Instant.fromEpochMilliseconds(1710000000000)
            val photo =
                JournalNote.Image(
                    creationTimestamp = time,
                    lastUpdated = time,
                    mediaRef = "photo",
                    location = NoteLocation(place = NotePlace(Uuid.random(), "Beach")),
                )
            val sticker = fakeSticker(time + 1.hours, photoUri = "photo", noteId = photo.uid)
            val notes = FakeJournalNotesRepository(listOf(photo))
            val grid = fakeLibraryContents(notes, stickers = flowOf(listOf(sticker)))
            grid.arrangement.show(LibraryKind.Sticker)
            val viewModel = openedAt(sticker.id, notes, grid)
            advanceUntilIdle()

            val open = assertIs<MediaDetailUiState.StickerContent>(viewModel.uiState.value)
            assertEquals("Beach", open.locationDisplayName)
            assertEquals(1, viewModel.viewerState.value.totalItems)

            viewModel.show(assertNotNull(open.source).id)
            advanceUntilIdle()
            assertEquals(photo.uid, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).mediaId)
        }

    @Test
    fun `a sticker whose photo is gone still opens`() =
        runTest(testDispatcher) {
            val sticker = fakeSticker(Instant.fromEpochMilliseconds(1710000000000), photoUri = "gone", noteId = Uuid.random())
            val notes = FakeJournalNotesRepository()
            val viewModel = openedAt(sticker.id, notes, fakeLibraryContents(notes, stickers = flowOf(listOf(sticker))))
            advanceUntilIdle()

            assertNull(assertIs<MediaDetailUiState.StickerContent>(viewModel.uiState.value).source)
        }

    @Test
    fun `a sticker that can't be made into a picture is not shared`() =
        runTest(testDispatcher) {
            val sticker = fakeSticker(Instant.fromEpochMilliseconds(1710000000000))
            val notes = FakeJournalNotesRepository()
            val unreadable =
                object : StickerBaker {
                    override suspend fun bake(
                        artwork: StickerArtwork,
                        style: StickerStyle,
                        sizePx: Int,
                        format: BakeFormat,
                    ): BakedSticker? = null
                }
            val files = StickerFiles(unreadable, NoPictures)
            val viewModel = openedAt(sticker.id, notes, fakeLibraryContents(notes, stickers = flowOf(listOf(sticker))), files)

            viewModel.shareSticker(sticker)
            advanceUntilIdle()

            assertTrue(viewModel.shareFailed.value)
            assertEquals(emptyList(), sharing.shared)
        }

    @Test
    fun `share hands over the open file`() =
        runTest(testDispatcher) {
            val viewModel = openedAt(twoImages().first)

            viewModel.share("content://media/first")

            assertEquals(listOf("content://media/first"), sharing.shared)
            assertFalse(viewModel.shareFailed.value)
        }

    @Test
    fun `a share that fails is reported until the next one`() =
        runTest(testDispatcher) {
            val viewModel = openedAt(twoImages().first)
            sharing.failure = IllegalStateException("No app can take it")
            viewModel.share("content://media/first")
            assertTrue(viewModel.shareFailed.value)

            sharing.failure = null
            viewModel.share("content://media/first")
            assertFalse(viewModel.shareFailed.value)
        }

    private fun openedAt(
        id: Uuid,
        notes: JournalNotesRepository = FakeJournalNotesRepository(),
        grid: LibraryContents? = null,
        stickerFiles: StickerFiles? = null,
    ) = MediaDetailViewModel(
        id,
        notes,
        contentRepository,
        indexedMediaRepository,
        resolveLocationUseCase,
        remoteDisplayManager,
        FakeTranscriptionRepository(),
        sharing,
        workContext = testDispatcher,
        stickerFiles = stickerFiles,
        gridContents = grid,
    )

    private val sharing =
        object : SharingLauncher by NoOpSharingLauncher {
            val shared = mutableListOf<String>()
            var failure: Exception? = null

            override fun shareContent(
                text: String?,
                mediaUris: List<String>,
                title: String?,
                chooserTitle: String?,
            ) {
                failure?.let { throw it }
                shared += mediaUris
            }
        }

    private fun transcript(
        noteId: Uuid,
        words: String,
    ) = TranscriptionData(
        noteId = noteId,
        text = words,
        status = TranscriptionStatus.COMPLETED,
        created = Instant.fromEpochMilliseconds(1710000000000),
        lastUpdated = Instant.fromEpochMilliseconds(1710000000000),
        id = Uuid.random(),
    )

    private fun twoImages(): Pair<Uuid, Uuid> {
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
        return firstMediaId to secondMediaId
    }
}

private object NoPictures : CanvasImageFiles {
    override suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String = error("There is nothing to write")
}
