package app.logdate.client.domain.places

import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.journals.NotePlace
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.shared.model.Location
import app.logdate.shared.model.Place
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class NamePlacesUseCaseTest {
    private val saved = SavedPlaces()
    private val geocoder = Towns()
    private val store = KeptPlaces()

    private fun namePlaces() = NamePlacesUseCase(saved, geocoder, store)

    @Test
    fun `a place the note names keeps that name`() =
        runTest {
            val home = NoteLocation(HOME.coordinates, NotePlace(Uuid.random(), "Grandma's"))

            assertEquals(mapOf(home to "Grandma's"), namePlaces()(setOf(home)).first())
            assertEquals(0, geocoder.asked)
        }

    @Test
    fun `somewhere near a saved place takes its name`() =
        runTest {
            saved.places.value = listOf(Place.UserDefined(Uuid.random(), "Home", 37.7600, -122.5100))

            assertEquals(mapOf(HOME to "Home"), namePlaces()(setOf(HOME)).first())
            assertEquals(0, geocoder.asked)
        }

    @Test
    fun `everything in one part of town is looked up once`() =
        runTest {
            val beach = (0 until 20).map { at(37.7510 + it * 0.0001, -122.5090) }.toSet()

            assertEquals(setOf("Town 3775"), namePlaces()(beach).first().values.toSet())
            assertEquals(1, geocoder.asked)
        }

    @Test
    fun `a town found before is not looked up again`() =
        runTest {
            namePlaces()(setOf(HOME)).first()

            assertEquals(mapOf(HOME to "Town 3776"), namePlaces()(setOf(HOME)).first())
            assertEquals(1, geocoder.asked)
        }

    @Test
    fun `slow lookups give the names known so far and then all of them`() =
        runTest {
            val far = at(51.5010, -0.1410)
            geocoder.beforeAnswer = { if (it.latitude > 50) delay(5.seconds) }
            val answers = mutableListOf<Map<NoteLocation, String>>()
            val collecting = launch { namePlaces()(setOf(HOME, far)).toList(answers) }
            advanceUntilIdle()
            collecting.cancel()

            assertEquals(listOf(mapOf(HOME to "Town 3776"), mapOf(HOME to "Town 3776", far to "Town 5150")), answers)
        }

    @Test
    fun `a geocoder that never answers leaves the place unnamed`() =
        runTest {
            geocoder.beforeAnswer = { awaitCancellation() }
            val answers = mutableListOf<Map<NoteLocation, String>>()
            val collecting = launch { namePlaces()(setOf(HOME)).toList(answers) }
            advanceUntilIdle()
            collecting.cancel()

            assertEquals(listOf(emptyMap()), answers)
        }

    @Test
    fun `saving a place names what was made there`() =
        runTest {
            val answers = mutableListOf<Map<NoteLocation, String>>()
            val collecting = launch { namePlaces()(setOf(HOME)).toList(answers) }
            advanceUntilIdle()
            saved.places.value = listOf(Place.UserDefined(Uuid.random(), "Home", 37.7600, -122.5100))
            advanceUntilIdle()
            collecting.cancel()

            assertEquals(listOf(mapOf(HOME to "Town 3776"), mapOf(HOME to "Home")), answers)
        }

    private class Towns : ReverseGeocodingProvider {
        var asked = 0
        var beforeAnswer: suspend (Location) -> Unit = {}

        override suspend fun reverseGeocode(location: Location): GeocodedAddress {
            asked++
            beforeAnswer(location)
            return GeocodedAddress(
                thoroughfare = "Main St",
                subLocality = null,
                locality = "Town ${floor(location.latitude * 100).toInt()}",
                adminArea = null,
            )
        }
    }

    private class SavedPlaces : UserPlacesRepository {
        val places = MutableStateFlow<List<Place>>(emptyList())

        override suspend fun getAllPlaces(): List<Place> = places.value

        override fun observeAllPlaces(): Flow<List<Place>> = places

        override suspend fun getPlacesNear(
            latitude: Double,
            longitude: Double,
            radiusMeters: Double,
        ): List<Place> = places.value

        override suspend fun getPlaceById(placeId: String): Place? = null

        override suspend fun createPlace(place: Place): Result<Place> = Result.success(place)

        override suspend fun updatePlace(place: Place): Result<Place> = Result.success(place)

        override suspend fun deletePlace(placeId: String): Result<Unit> = Result.success(Unit)

        override suspend fun searchPlaces(query: String): List<Place> = emptyList()
    }

    private class KeptPlaces : PlaceResolutionCacheStore {
        private val rows = mutableMapOf<Pair<Int, Int>, CachedPlaceRow>()

        override suspend fun get(
            cellX: Int,
            cellY: Int,
        ): CachedPlaceRow? = rows[cellX to cellY]

        override suspend fun upsert(row: CachedPlaceRow) {
            rows[row.cellX to row.cellY] = row
        }

        override suspend fun deleteNeighborhood(
            minX: Int,
            maxX: Int,
            minY: Int,
            maxY: Int,
        ) = Unit

        override suspend fun deleteExpired(nowMs: Long) = Unit
    }

    private companion object {
        fun at(
            latitude: Double,
            longitude: Double,
        ) = NoteLocation(NoteCoordinates(latitude, longitude))

        val HOME = at(37.7601, -122.5101)
    }
}
