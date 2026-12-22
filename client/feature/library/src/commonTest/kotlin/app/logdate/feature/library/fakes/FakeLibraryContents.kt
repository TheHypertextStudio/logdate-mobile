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
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A Library where nobody saved a place and no town can be looked up, so only places that notes name have one. */
fun fakeLibraryContents(
    notes: JournalNotesRepository = FakeJournalNotesRepository(),
    indexedMedia: IndexedMediaRepository = FakeIndexedMediaRepository(),
    preferences: LogdatePreferencesDataSource = LogdatePreferencesDataSource(InMemoryPreferences()),
) = LibraryContents(notes, indexedMedia, NamePlacesUseCase(NoSavedPlaces, NoTowns), LibraryArrangement(preferences))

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
