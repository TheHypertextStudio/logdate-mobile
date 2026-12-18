package app.logdate.client.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.logdate.client.database.entities.rewind.RewindEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Looking a Rewind up by id against the real database. A Rewind that was deleted or regenerated
 * under a new id must read as missing, because the detail screen shows that state instead of a
 * blank page or an error.
 */
class RewindLookupDaoJvmTest {
    @Test
    fun `an id with no Rewind reads as missing instead of failing`() =
        withDatabase { database ->
            assertNull(database.rewindDao().getRewindById(Uuid.random()).first())
        }

    @Test
    fun `a deleted Rewind reads as missing`() =
        withDatabase { database ->
            val rewind = rewind()
            database.rewindDao().insertRewind(rewind)
            assertEquals(rewind.uid, database.rewindDao().getRewindById(rewind.uid).first()?.uid)

            database.rewindDao().deleteRewind(rewind.uid)

            assertNull(database.rewindDao().getRewindById(rewind.uid).first())
        }

    private fun rewind(): RewindEntity {
        val week = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        return RewindEntity(
            uid = Uuid.random(),
            startDate = week,
            endDate = week,
            generationDate = week,
            label = "2023#46",
            title = "A quiet week",
        )
    }

    private fun withDatabase(block: suspend (LogDateDatabase) -> Unit) =
        runTest {
            val database = Room.inMemoryDatabaseBuilder<LogDateDatabase>().setDriver(BundledSQLiteDriver()).build()
            try {
                block(database)
            } finally {
                database.close()
            }
        }
}
