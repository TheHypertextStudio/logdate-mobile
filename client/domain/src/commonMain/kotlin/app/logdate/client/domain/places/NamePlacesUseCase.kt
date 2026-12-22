package app.logdate.client.domain.places

import app.logdate.client.domain.location.history.geographicDistance
import app.logdate.client.location.places.GeocodedAddress
import app.logdate.client.location.places.ReverseGeocodingProvider
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.client.repository.places.UserPlacesRepository
import app.logdate.shared.model.AltitudeUnit
import app.logdate.shared.model.Location
import app.logdate.shared.model.LocationAltitude
import app.logdate.shared.model.Place
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Names where things were made, for arranging many of them by place.
 *
 * A place the person saved, such as Home, keeps its own name. Anywhere else gets the name of its town,
 * so a trip stays together instead of splitting into every street and café. Only the device's own
 * geocoder is asked, never a paid place search, and only once for each square of about a kilometer.
 * Answers are kept for [TownLifetime].
 */
class NamePlacesUseCase(
    private val userPlacesRepository: UserPlacesRepository,
    private val geocoder: ReverseGeocodingProvider,
    private val store: PlaceResolutionCacheStore? = null,
    private val clock: Clock = Clock.System,
) {
    private val towns = MutableStateFlow<Map<TownSquare, String>>(emptyMap())

    /** When each square that got no answer was asked about, so a change to what is shown does not ask again at once. */
    private val unanswered = MutableStateFlow<Map<TownSquare, Instant>>(emptyMap())

    /**
     * The name of each of [locations] that has one, again whenever a saved place changes.
     *
     * Waits up to [FirstWait] so that what is shown moves as little as possible, then answers with the
     * names it has. When some were still missing it answers once more after the last of them.
     */
    operator fun invoke(locations: Set<NoteLocation>): Flow<Map<NoteLocation, String>> =
        channelFlow {
            userPlacesRepository.observeAllPlaces().distinctUntilChanged().collectLatest { saved ->
                val known = locations.mapNotNull { place -> place.savedName(saved)?.let { place to it } }.toMap()
                val squares = (locations - known.keys).mapNotNull { place -> place.square()?.let { place to it } }.toMap()

                fun names() = known + squares.mapNotNull { (place, square) -> towns.value[square]?.let { place to it } }

                val recentlyAsked = unanswered.value.filterValues { it > clock.now() - AskAgainAfter }.keys
                val lookups = findTowns(squares.values.toSet() - towns.value.keys - recentlyAsked)
                val finished = withTimeoutOrNull(FirstWait) { lookups.joinAll() } != null
                send(names())
                if (!finished) {
                    lookups.joinAll()
                    send(names())
                }
            }
        }.distinctUntilChanged()

    private fun NoteLocation.savedName(saved: List<Place>): String? {
        val latitude = effectiveLatitude
        val longitude = effectiveLongitude
        displayName?.takeIf { it.isNotBlank() }?.let { return it }
        if (latitude == null || longitude == null) return null
        return saved
            .map { it to geographicDistance(latitude, longitude, it.latitude, it.longitude) }
            .filter { (place, distance) -> distance <= maxOf(SAVED_PLACE_METERS, (place as? Place.UserDefined)?.radiusMeters ?: 0.0) }
            .minByOrNull { (_, distance) -> distance }
            ?.first
            ?.name
    }

    private fun CoroutineScope.findTowns(squares: Set<TownSquare>) =
        Semaphore(LOOKUPS_AT_ONCE).let { turns ->
            squares.map { square -> launch { turns.withPermit { findTown(square) } } }
        }

    private suspend fun findTown(square: TownSquare) {
        try {
            val name = keptName(square) ?: askForName(square) ?: return
            towns.update { it + (square to name) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // The place stays unnamed for now and is looked up again next time.
            Napier.w("Couldn't look up the name of a town", failure)
        }
    }

    private suspend fun keptName(square: TownSquare): String? =
        store
            ?.get(square.storedX, square.y)
            ?.takeIf { it.resultKind == TOWN && it.expiresAtMs > clock.now().toEpochMilliseconds() }
            ?.payloadJson

    private suspend fun askForName(square: TownSquare): String? {
        val address = withTimeoutOrNull(LookupTimeout) { geocoder.reverseGeocode(square.center) }
        val name = address?.townName()
        if (name == null) {
            unanswered.update { it + (square to clock.now()) }
            return null
        }
        val now = clock.now()
        store?.upsert(
            CachedPlaceRow(
                cellX = square.storedX,
                cellY = square.y,
                resultKind = TOWN,
                payloadJson = name,
                resolvedAtMs = now.toEpochMilliseconds(),
                expiresAtMs = (now + TownLifetime).toEpochMilliseconds(),
            ),
        )
        return name
    }

    /** About a kilometer on each side, small enough to stay inside one town. */
    private data class TownSquare(
        val x: Int,
        val y: Int,
    ) {
        /** Far outside the squares [PlaceResolutionCache] keeps in the same table. */
        val storedX: Int get() = x + STORED_TOWN_OFFSET

        val center: Location
            get() =
                Location(
                    latitude = (x + 0.5) / SQUARES_PER_DEGREE,
                    longitude = (y + 0.5) / SQUARES_PER_DEGREE,
                    altitude = LocationAltitude(0.0, AltitudeUnit.METERS),
                )
    }

    private fun NoteLocation.square(): TownSquare? {
        val latitude = effectiveLatitude ?: return null
        val longitude = effectiveLongitude ?: return null
        return TownSquare(floor(latitude * SQUARES_PER_DEGREE).toInt(), floor(longitude * SQUARES_PER_DEGREE).toInt())
    }

    private companion object {
        const val SAVED_PLACE_METERS = 100.0
        const val SQUARES_PER_DEGREE = 100.0
        const val STORED_TOWN_OFFSET = 10_000_000
        const val LOOKUPS_AT_ONCE = 4
        const val TOWN = "TOWN"
        val FirstWait = 2.seconds
        val LookupTimeout = 10.seconds
        val TownLifetime = 90.days
        val AskAgainAfter = 5.minutes
    }
}

private fun GeocodedAddress.townName(): String? = listOf(locality, subLocality, adminArea).firstOrNull { !it.isNullOrBlank() }?.trim()
