package app.logdate.client.data.notes

import app.logdate.client.database.dao.PlaceDao
import app.logdate.client.repository.journals.NotePlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

/**
 * Resolves and observes semantic [NotePlace] records referenced by persisted notes.
 */
interface NotePlaceResolver {
    suspend fun get(placeId: Uuid): NotePlace?

    fun observeAll(): Flow<Map<Uuid, NotePlace>>

    fun observeByIds(placeIds: Set<Uuid>): Flow<Map<Uuid, NotePlace>> =
        if (placeIds.isEmpty()) {
            flowOf(emptyMap())
        } else {
            observeAll().map { places -> places.filterKeys { it in placeIds } }
        }
}

/**
 * [NotePlaceResolver] backed by [PlaceDao].
 *
 * @property placeDao DAO used to query and observe saved places.
 */
class DatabaseNotePlaceResolver(
    private val placeDao: PlaceDao,
) : NotePlaceResolver {
    override suspend fun get(placeId: Uuid): NotePlace? = placeDao.getById(placeId)?.toNotePlace()

    override fun observeAll(): Flow<Map<Uuid, NotePlace>> =
        placeDao.observeAll().map { places ->
            places.associate { place ->
                place.id to place.toNotePlace()
            }
        }

    override fun observeByIds(placeIds: Set<Uuid>): Flow<Map<Uuid, NotePlace>> =
        when {
            placeIds.isEmpty() -> {
                flowOf(emptyMap())
            }

            placeIds.size > PLACE_QUERY_BATCH_SIZE -> {
                observeAll().map { places -> places.filterKeys { it in placeIds } }
            }

            else -> {
                placeDao.observeByIds(placeIds.toList()).map { places ->
                    places.associate { place ->
                        place.id to place.toNotePlace()
                    }
                }
            }
        }
}

/** No-op [NotePlaceResolver] that resolves no places, used when place lookup is unavailable. */
object EmptyNotePlaceResolver : NotePlaceResolver {
    override suspend fun get(placeId: Uuid): NotePlace? = null

    override fun observeAll(): Flow<Map<Uuid, NotePlace>> = flowOf(emptyMap())

    override fun observeByIds(placeIds: Set<Uuid>): Flow<Map<Uuid, NotePlace>> = flowOf(emptyMap())
}

/** Stays well under SQLite's bound-parameter limit for `IN (...)` lookups. */
private const val PLACE_QUERY_BATCH_SIZE = 500
