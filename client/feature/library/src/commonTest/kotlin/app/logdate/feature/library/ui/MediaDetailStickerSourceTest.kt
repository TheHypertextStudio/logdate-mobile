package app.logdate.feature.library.ui

import app.logdate.client.domain.places.ResolveLocationToPlaceUseCase
import app.logdate.client.location.places.ExternalPlacesProvider
import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.PlaceSuggestion
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.media.display.UnavailableRemoteDisplayManager
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalContentRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.ui.detail.MediaDetailUiState
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The media detail names the note a photo belongs to, so a sticker made from it opens that moment. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailStickerSourceTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val capturedAt = Instant.parse("2026-03-01T12:00:00Z")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a photo from a note names that note`() =
        runTest(dispatcher) {
            val note = JournalNote.Image(creationTimestamp = capturedAt, lastUpdated = capturedAt, mediaRef = "file:///lake.jpg")
            val media = indexed(IndexedMedia.Image(Uuid.random(), "file:///lake.jpg", capturedAt))
            val viewModel = viewModel(note.uid, FakeJournalNotesRepository(listOf(note)), media)

            val job = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(note.uid, assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).sourceNoteId)
            job.cancel()
        }

    @Test
    fun `a photo in no note has no source note`() =
        runTest(dispatcher) {
            val mediaId = Uuid.random()
            val media = indexed(IndexedMedia.Image(mediaId, "file:///gallery.jpg", capturedAt))
            val viewModel = viewModel(mediaId, FakeJournalNotesRepository(emptyList()), media)

            val job = launch { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertNull(assertIs<MediaDetailUiState.ImageContent>(viewModel.uiState.value).sourceNoteId)
            job.cancel()
        }

    private fun indexed(image: IndexedMedia.Image) = FakeIndexedMediaRepository().apply { setMedia(listOf(image)) }

    private fun viewModel(
        mediaId: Uuid,
        notes: FakeJournalNotesRepository,
        media: FakeIndexedMediaRepository,
    ) = MediaDetailViewModel(
        mediaId,
        notes,
        FakeJournalContentRepository(),
        media,
        noPlaces(),
        UnavailableRemoteDisplayManager(),
        FakeTranscriptionRepository(),
        NoOpSharingLauncher,
        workContext = dispatcher,
    )

    private fun noPlaces() =
        ResolveLocationToPlaceUseCase(
            userPlacesRepository =
                object : UserPlacesRepository {
                    override suspend fun getAllPlaces(): List<Place> = emptyList()

                    override fun observeAllPlaces() = flowOf(emptyList<Place>())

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
                object : ExternalPlacesProvider {
                    override suspend fun searchNearbyPlaces(location: Location): List<PlaceSuggestion> = emptyList()
                },
            reverseGeocodingProvider =
                object : ReverseGeocodingProvider {
                    override suspend fun reverseGeocode(location: Location): GeocodedAddress? = null
                },
        )
}
