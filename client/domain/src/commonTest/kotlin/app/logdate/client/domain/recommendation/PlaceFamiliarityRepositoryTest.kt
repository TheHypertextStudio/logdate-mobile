package app.logdate.client.domain.recommendation

import app.logdate.client.datastore.KeyValueStorage
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class PlaceFamiliarityRepositoryTest {
    /** Suspends between a read and the following write, as real storage does. */
    private class YieldingStorage(
        private val delegate: FakeKeyValueStorage = FakeKeyValueStorage(),
    ) : KeyValueStorage by delegate {
        var reads = 0
            private set

        override suspend fun getStringOrThrow(key: String): String? {
            reads++
            yield()
            return delegate.getString(key)
        }
    }

    private val start = Instant.fromEpochSeconds(1_700_000_000)

    @Test
    fun `visits recorded at the same time are all counted`() =
        runTest {
            val repository = DefaultPlaceFamiliarityRepository(YieldingStorage())
            var day = 0

            repeat(2) {
                launch {
                    repeat(25) { repository.recordVisit("cafe", "Cafe", start + (day++).days) }
                }
            }
            testScheduler.advanceUntilIdle()

            assertEquals(50, repository.get("cafe")?.visitCount)
        }

    @Test
    fun `places for a day are looked up with one read and only visited ones are returned`() =
        runTest {
            val storage = YieldingStorage()
            val repository = DefaultPlaceFamiliarityRepository(storage)
            repository.recordVisit("cafe", "Cafe", start)
            repository.recordVisit("park", "Park", start)
            val readsBefore = storage.reads

            val records = repository.getAll(listOf("cafe", "never visited"))

            assertEquals(setOf("cafe"), records.keys)
            assertEquals(1, storage.reads - readsBefore)
        }
}
