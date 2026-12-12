package app.logdate.wear.launch

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.SyncableJournalNotesRepository
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.wear.capture.WatchCaptureWriteGuard
import app.logdate.wear.capture.WatchRemovedException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SetAsideJournalRecoveryTest {
    private lateinit var root: File
    private lateinit var notes: SyncableJournalNotesRepository
    private lateinit var outbox: SyncMetadataService
    private val existing = mutableSetOf<Uuid>()
    private var opens = 0

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("set-aside").toFile()
        notes = mockk(relaxed = true)
        outbox = mockk(relaxed = true)
        coEvery { notes.getNoteById(any()) } answers { if (firstArg<Uuid>() in existing) note(firstArg()) else null }
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun aMomentStillWaitingToSendIsSavedAsNewSoItIsSent() =
        runTest {
            val waiting = note()
            val folder = folder("1")

            val restored = recovery(content(listOf(waiting), waitingToSend = setOf(waiting.uid))).recoverAll()

            assertEquals(1, restored)
            coVerify(exactly = 1) { notes.create(waiting) }
            coVerify(exactly = 0) { notes.createFromSync(any()) }
            assertTrue(File(folder, SetAsideJournalRecovery.RECOVERED).exists())
            assertTrue(File(folder, "logdate").exists(), "The set-aside files are never deleted")
        }

    @Test
    fun aMomentThePhoneAlreadyHoldsIsSavedOnlyOnTheWatch() =
        runTest {
            val delivered = note()
            folder("1")

            recovery(content(listOf(delivered), waitingToSend = emptySet())).recoverAll()

            coVerify(exactly = 1) { notes.createFromSync(delivered) }
            coVerify(exactly = 0) { notes.create(any<JournalNote>()) }
        }

    @Test
    fun withoutTheOldOutboxEveryMomentIsSentSoNoneIsLeftOnlyOnTheWatch() =
        runTest {
            val first = note()
            val second = note()
            folder("1")

            recovery(content(listOf(first, second), waitingToSend = null)).recoverAll()

            coVerify(exactly = 1) { notes.create(first) }
            coVerify(exactly = 1) { notes.create(second) }
        }

    @Test
    fun aMomentAlreadyInTheJournalIsLeftAsItIs() =
        runTest {
            val present = note()
            existing += present.uid
            folder("1")

            val restored = recovery(content(listOf(present), waitingToSend = setOf(present.uid))).recoverAll()

            assertEquals(0, restored)
            coVerify(exactly = 0) { notes.create(any<JournalNote>()) }
            coVerify(exactly = 0) { notes.createFromSync(any()) }
        }

    @Test
    fun aMomentThatFailsToSaveDoesNotHoldUpTheOthers() =
        runTest {
            val failing = note()
            val fine = note()
            coEvery { notes.create(failing) } throws IllegalStateException("bad row")
            val folder = folder("1")

            val restored = recovery(content(listOf(failing, fine), waitingToSend = null)).recoverAll()

            assertEquals(1, restored)
            coVerify(exactly = 1) { notes.create(fine) }
            assertTrue(File(folder, SetAsideJournalRecovery.RECOVERED).readText().contains("failed=1"))
        }

    @Test
    fun aFolderIsReadOnlyOnce() =
        runTest {
            folder("1")
            val recovery = recovery(content(listOf(note()), waitingToSend = null))

            recovery.recoverAll()
            recovery.recoverAll()

            assertEquals(1, opens)
        }

    @Test
    fun aJournalNoKeyOpensIsMarkedAndKeptButNeverReadAgain() =
        runTest {
            val folder = folder("1")
            val recovery =
                recovery(open = {
                    opens++
                    null
                })

            recovery.recoverAll()
            recovery.recoverAll()

            assertEquals(1, opens)
            assertTrue(File(folder, SetAsideJournalRecovery.UNREADABLE).exists())
            assertTrue(File(folder, "logdate").exists())
        }

    @Test
    fun aFolderWithoutAJournalFileIsMarkedWithoutOpeningIt() =
        runTest {
            val folder = File(root, "1").apply { mkdirs() }
            File(folder, "passphrase_backup").writeText("key")

            recovery(open = {
                opens++
                null
            }).recoverAll()

            assertEquals(0, opens)
            assertTrue(File(folder, SetAsideJournalRecovery.UNREADABLE).exists())
        }

    @Test
    fun aJournalThatCanNotBeCopiedYetIsTriedAgainAtTheNextLaunch() =
        runTest {
            val folder = folder("1")
            var fail = true
            val recovery =
                recovery(open = {
                    opens++
                    if (fail) {
                        throw IOException("no room")
                    } else {
                        FakeJournal(
                            content(listOf(note()), waitingToSend = null),
                        )
                    }
                })

            recovery.recoverAll()
            assertFalse(File(folder, SetAsideJournalRecovery.RECOVERED).exists())
            assertFalse(File(folder, SetAsideJournalRecovery.UNREADABLE).exists())

            fail = false
            assertEquals(1, recovery.recoverAll())
            assertTrue(File(folder, SetAsideJournalRecovery.RECOVERED).exists())
        }

    @Test
    fun aWatchBeingRemovedRestoresNothingAndLeavesTheFolderUnmarked() =
        runTest {
            val folder = folder("1")
            val removed =
                object : WatchCaptureWriteGuard {
                    override suspend fun <T> write(block: suspend () -> T): T = throw WatchRemovedException()
                }

            val restored = recovery(content(listOf(note()), waitingToSend = null), guard = removed).recoverAll()

            assertEquals(0, restored)
            coVerify(exactly = 0) { notes.create(any<JournalNote>()) }
            assertFalse(File(folder, SetAsideJournalRecovery.RECOVERED).exists())
        }

    @Test
    fun aDeletionTheOldJournalStillHadToSendIsSentAgain() =
        runTest {
            val deleted = Uuid.random()
            val since = Uuid.random()
            existing += since
            folder("1")

            recovery(
                SetAsideContent(
                    notes = emptyList(),
                    waitingToSend = emptySet(),
                    deletionsToSend = setOf(deleted, since),
                ),
            ).recoverAll()

            coVerify(exactly = 1) {
                outbox.enqueuePending(deleted.toString(), EntityType.NOTE, PendingOperation.DELETE)
            }
            coVerify(exactly = 0) { outbox.enqueuePending(since.toString(), any(), any()) }
        }

    @Test
    fun theReadCopyIsClosedAfterReading() =
        runTest {
            folder("1")
            val journal = FakeJournal(content(listOf(note()), waitingToSend = null))

            recovery(open = { journal }).recoverAll()

            assertTrue(journal.closed)
        }

    private fun recovery(
        content: SetAsideContent? = null,
        guard: WatchCaptureWriteGuard = WatchCaptureWriteGuard.Unrestricted,
        open: suspend (File) -> SetAsideJournal? = {
            opens++
            content?.let(::FakeJournal)
        },
    ) = SetAsideJournalRecovery(root, open, notes, outbox, guard)

    private fun folder(name: String): File =
        File(root, name).apply {
            mkdirs()
            File(this, "logdate").writeText("journal")
        }

    private fun content(
        notes: List<JournalNote>,
        waitingToSend: Set<Uuid>?,
    ) = SetAsideContent(notes = notes, waitingToSend = waitingToSend)

    private fun note(id: Uuid = Uuid.random()): JournalNote =
        JournalNote.Text(
            uid = id,
            creationTimestamp = Instant.fromEpochMilliseconds(1_000),
            lastUpdated = Instant.fromEpochMilliseconds(1_000),
            content = "A moment",
        )

    private class FakeJournal(
        private val content: SetAsideContent,
    ) : SetAsideJournal {
        var closed = false

        override suspend fun read(): SetAsideContent = content

        override fun close() {
            closed = true
        }
    }
}
