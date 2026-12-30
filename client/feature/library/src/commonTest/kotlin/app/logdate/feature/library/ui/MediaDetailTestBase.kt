package app.logdate.feature.library.ui

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.domain.places.ResolveLocationToPlaceUseCase
import app.logdate.client.location.places.ExternalPlacesProvider
import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.PlaceSuggestion
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.media.display.UnavailableRemoteDisplayManager
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMedia
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.client.sharing.ShareAction
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.library.fakes.FakeIndexedMediaRepository
import app.logdate.feature.library.fakes.FakeJournalContentRepository
import app.logdate.feature.library.fakes.FakeJournalNotesRepository
import app.logdate.feature.library.fakes.FakeTranscriptionRepository
import app.logdate.feature.library.ui.arrange.LibraryContents
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.feature.library.ui.detail.StickerFiles
import app.logdate.feature.postcards.ui.CanvasImageFiles
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Shared test harness and fixtures for [MediaDetailViewModel] unit tests. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class MediaDetailTestBase {
    protected val testDispatcher = UnconfinedTestDispatcher()
    protected val contentRepository = FakeJournalContentRepository()
    protected val indexedMediaRepository = FakeIndexedMediaRepository()
    protected val remoteDisplayManager = UnavailableRemoteDisplayManager()
    protected val sharing = RecordingMediaSharingLauncher()
    protected val resolveLocationUseCase =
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

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    protected fun openedAt(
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

    protected fun transcript(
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

    protected fun twoImages(): Pair<Uuid, Uuid> {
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

    protected class RecordingMediaSharingLauncher : SharingLauncher by NoOpSharingLauncher {
        val shared = mutableListOf<String>()
        var failure: Exception? = null

        override fun shareContent(
            text: String?,
            mediaUris: List<String>,
            title: String?,
            chooserTitle: String?,
            actions: List<ShareAction>,
        ) {
            failure?.let { throw it }
            shared += mediaUris
        }
    }
}

internal object NoPictures : CanvasImageFiles {
    override suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String = error("There is nothing to write")
}
