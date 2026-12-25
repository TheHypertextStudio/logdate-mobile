package app.logdate.client.data.rewind

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.logdate.client.database.LogDateDatabase
import app.logdate.shared.model.RewindGenerationRequest
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class DefaultRewindGenerationManagerTest {
    private val database = Room.inMemoryDatabaseBuilder<LogDateDatabase>().setDriver(BundledSQLiteDriver()).build()
    private var now = Instant.parse("2026-12-21T09:00:00Z")
    private val clock =
        object : Clock {
            override fun now(): Instant = now
        }
    private val manager = DefaultRewindGenerationManager(database.rewindGenerationRequestDao(), clock)
    private val end = Instant.parse("2026-12-21T00:00:00Z")
    private val start = end - 7.days

    @AfterTest
    fun tearDown() {
        database.close()
    }

    @Test
    fun `a running request is shared by later callers`() =
        runBlocking {
            val first = manager.requestGeneration(start, end)
            now += 1.minutes

            assertTrue(manager.isGenerationInProgress(start, end))
            assertEquals(first.id, manager.requestGeneration(start, end).id)
        }

    @Test
    fun `a request left behind when the app was killed stops blocking its period`() =
        runBlocking {
            val abandoned = manager.requestGeneration(start, end)
            now += 11.minutes

            assertFalse(manager.isGenerationInProgress(start, end))
            assertNotEquals(abandoned.id, manager.requestGeneration(start, end).id)
            assertTrue(manager.isGenerationInProgress(start, end))
        }

    @Test
    fun `a request stamped in the future does not block its period`() =
        runBlocking {
            val futureStamped = manager.requestGeneration(start, end)
            now -= 1.minutes

            assertFalse(manager.isGenerationInProgress(start, end))
            assertNotEquals(futureStamped.id, manager.requestGeneration(start, end).id)
            assertTrue(manager.isGenerationInProgress(start, end))
        }

    @Test
    fun `a retry after a failure counts as in progress`() =
        runBlocking {
            val failed = manager.requestGeneration(start, end)
            manager.updateRequestStatus(failed.id, RewindGenerationRequest.Status.FAILED, "No content")
            assertFalse(manager.isGenerationInProgress(start, end))

            val retry = manager.requestGeneration(start, end)

            assertEquals(RewindGenerationRequest.Status.PENDING, manager.getGenerationRequest(retry.id)?.status)
            assertTrue(manager.isGenerationInProgress(start, end))
        }
}
