package app.logdate.feature.library.fakes

import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.domain.places.NamePlacesUseCase
import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.media.IndexedMediaRepository
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.feature.library.ui.arrange.LibraryArrangement
import app.logdate.feature.library.ui.arrange.LibraryContents
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerPlace
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A Library where nobody saved a place and no town can be looked up, so only places that notes name have one. */
fun fakeLibraryContents(
    notes: JournalNotesRepository = FakeJournalNotesRepository(),
    indexedMedia: IndexedMediaRepository = FakeIndexedMediaRepository(),
    preferences: LogdatePreferencesDataSource = LogdatePreferencesDataSource(InMemoryPreferences()),
    canvases: Flow<List<CanvasCover>> = flowOf(emptyList()),
    stickers: Flow<List<Sticker>> = flowOf(emptyList()),
) = LibraryContents(notes, indexedMedia, NamePlacesUseCase(NoSavedPlaces, NoTowns), LibraryArrangement(preferences), canvases, stickers)

/** A sticker cut from the photo at [photoUri], in the entry [noteId]. */
fun fakeSticker(
    createdAt: Instant,
    photoUri: String = "photo",
    noteId: Uuid? = null,
    place: StickerPlace? = null,
    artwork: StickerArtwork = StickerArtwork(uri = "sticker.png", sha256 = "", width = 640, height = 480),
) = Sticker(
    id = Uuid.random(),
    kind = StickerKind.CUTOUT,
    artwork = artwork,
    maskUri = null,
    source = StickerSource.Cutout(mediaRef = photoUri, noteId = noteId, engine = "manual"),
    sourceCapturedAt = null,
    sourcePlace = place,
    favorite = false,
    style = StickerStyle.Default,
    label = null,
    description = null,
    createdAt = createdAt,
    updatedAt = createdAt,
    syncVersion = 0,
)

/** A finished postcard or carousel with the photos of these entries on it. */
fun fakeCanvas(
    createdAt: Instant,
    photosOf: List<Uuid> = emptyList(),
    isCarousel: Boolean = false,
) = CanvasCover(
    PostcardDocument(
        id = Uuid.random(),
        title = "",
        createdAt = createdAt,
        modifiedAt = createdAt,
        frame = if (isCarousel) CanvasFrame.carousel() else CanvasFrame(),
        elements = photosOf.map { CanvasElement.Photo(id = Uuid.random(), momentRef = it, mediaUri = "photo") },
    ),
    stickerUris = emptyMap(),
)

private object NoTowns : ReverseGeocodingProvider {
    override suspend fun reverseGeocode(location: Location): GeocodedAddress? = null
}

private object NoSavedPlaces : UserPlacesRepository {
    override suspend fun getAllPlaces(): List<Place> = emptyList()

    override fun observeAllPlaces(): Flow<List<Place>> = flowOf(emptyList())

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
}
