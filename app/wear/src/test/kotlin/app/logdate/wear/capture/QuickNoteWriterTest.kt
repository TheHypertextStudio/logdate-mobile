package app.logdate.wear.capture

import app.logdate.client.domain.activity.CaptureActivitySource
import app.logdate.client.repository.journals.CaptureActivity
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.NoteCoordinates
import app.logdate.client.repository.journals.NoteLocation
import app.logdate.wear.location.WearLocationCaptureCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class QuickNoteWriterTest {
    private val notesRepository = mockk<JournalNotesRepository>()
    private val locationCaptureCoordinator = mockk<WearLocationCaptureCoordinator>()
    private val now = Instant.fromEpochMilliseconds(1_710_000_000_000L)
    private val created = slot<JournalNote>()

    @Before
    fun setUp() {
        coEvery { locationCaptureCoordinator.captureForJournalEntry() } returns null
        coEvery { notesRepository.create(capture(created)) } returns Uuid.random()
    }

    @Test
    fun `a feeling is saved as a mood check-in note`() =
        runTest {
            assertTrue(writer().save(Feeling.GOOD))

            val note = created.captured as JournalNote.Text
            assertEquals(MomentNoteCodec.encode(Feeling.GOOD), note.content)
            assertEquals(now, note.creationTimestamp)
        }

    @Test
    fun `a check-in made in a vehicle records it`() =
        runTest {
            writer(activity = { CaptureActivity.IN_VEHICLE }).save(Feeling.GOOD)

            assertEquals(CaptureActivity.IN_VEHICLE, created.captured.capturedDuring)
        }

    @Test
    fun `the place is saved with the check-in`() =
        runTest {
            val location = NoteLocation(coordinates = NoteCoordinates(latitude = 51.5, longitude = -0.12))
            coEvery { locationCaptureCoordinator.captureForJournalEntry() } returns location

            writer().save(Feeling.GREAT)

            assertEquals(location, created.captured.location)
        }

    @Test
    fun `a check-in that cannot be stored reports false`() =
        runTest {
            coEvery { notesRepository.create(any<JournalNote>()) } throws IllegalStateException("database closed")

            assertFalse(writer().save(Feeling.SAD))
        }

    @Test
    fun `written text is saved as a text note without its outer spaces`() =
        runTest {
            assertTrue(writer().save("  Coffee with Sam "))

            assertEquals("Coffee with Sam", (created.captured as JournalNote.Text).content)
        }

    @Test
    fun `blank text is not saved`() =
        runTest {
            assertFalse(writer().save("   "))

            coVerify(exactly = 0) { notesRepository.create(any<JournalNote>()) }
        }

    @Test
    fun `a place or activity that can't be read never stops a save`() =
        runTest {
            coEvery { locationCaptureCoordinator.captureForJournalEntry() } throws
                IllegalStateException("settings unreadable")

            val saved = writer(activity = { error("activity store unreadable") }).saveFeeling(Feeling.GOOD)

            assertEquals(QuickSave.SAVED, saved)
            assertEquals(null, created.captured.location)
            assertEquals(null, created.captured.capturedDuring)
        }

    @Test
    fun `a note made while the watch is being removed is refused, not failed`() =
        runTest {
            val removing =
                object : WatchCaptureWriteGuard {
                    override suspend fun <T> write(block: suspend () -> T): T = throw WatchRemovedException()
                }

            assertEquals(QuickSave.REFUSED, writer(guard = removing).saveText("Coffee"))
            coVerify(exactly = 0) { notesRepository.create(any<JournalNote>()) }
        }

    @Test
    fun `a full watch is reported as full`() =
        runTest {
            coEvery { notesRepository.create(any<JournalNote>()) } throws
                RuntimeException("Wrapped", SQLiteFullException())

            assertEquals(QuickSave.STORAGE_FULL, writer().saveText("Coffee"))
        }

    @Test
    fun `any other write failure is a storage failure`() =
        runTest {
            coEvery { notesRepository.create(any<JournalNote>()) } throws IllegalStateException("disk I/O error")

            assertEquals(QuickSave.STORAGE_FAILED, writer().saveText("Coffee"))
        }

    @Test
    fun `blank text reports nothing to save`() =
        runTest {
            assertEquals(QuickSave.NOTHING, writer().saveText("   "))
        }

    private fun writer(
        activity: CaptureActivitySource = CaptureActivitySource.None,
        guard: WatchCaptureWriteGuard = WatchCaptureWriteGuard.Unrestricted,
    ) = QuickNoteWriter(
        notesRepository = notesRepository,
        locationCaptureCoordinator = locationCaptureCoordinator,
        clock = FixedClock(now),
        captureGuard = guard,
        captureActivity = activity,
    )

    /** Same simple name as Android's, which is how the watch recognises a full disk. */
    private class SQLiteFullException : RuntimeException("database or disk is full")

    private class FixedClock(
        private val instant: Instant,
    ) : Clock {
        override fun now(): Instant = instant
    }
}
