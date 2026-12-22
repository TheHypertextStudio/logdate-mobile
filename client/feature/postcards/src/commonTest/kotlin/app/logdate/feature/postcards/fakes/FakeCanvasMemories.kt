package app.logdate.feature.postcards.fakes

import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryPhoto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

/** In-memory [CanvasMemories] for tests. Photos without a shape read as square. */
class FakeCanvasMemories(
    photos: List<MemoryPhoto> = emptyList(),
    days: List<DayMaterial> = emptyList(),
    private val months: List<Pair<Int, MemoryPhoto>> = emptyList(),
) : CanvasMemories {
    private val allPhotos = MutableStateFlow(photos)
    private val allDays = MutableStateFlow(days)

    override fun observeDay(day: LocalDate): Flow<DayMaterial> = allDays.map { days -> days.find { it.day == day } ?: DayMaterial(day) }

    override fun observeAllPhotos(): Flow<List<MemoryPhoto>> = allPhotos

    override suspend fun photos(mediaIds: List<Uuid>): List<MemoryPhoto> =
        mediaIds.mapNotNull { id ->
            allPhotos.value.find {
                it.momentRef == id
            }
        }

    override suspend fun photoOfEachMonth(year: Int): List<Pair<Int, MemoryPhoto>> = months

    override suspend fun withShapes(photos: List<MemoryPhoto>): List<MemoryPhoto> =
        photos.map { it.copy(aspectRatio = it.aspectRatio ?: 1f) }
}
