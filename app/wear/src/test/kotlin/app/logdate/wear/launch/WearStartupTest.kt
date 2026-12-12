package app.logdate.wear.launch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class WearStartupTest {
    @Test
    fun successfulObserverPartsAreNotDuplicatedAfterALaterFailure() {
        val observers = WearStartupObservers()
        var firstStarts = 0
        var secondAttempts = 0
        repeat(2) {
            runCatching {
                observers.start("first") { firstStarts++ }
                observers.start("second") {
                    secondAttempts++
                    check(secondAttempts > 1)
                }
            }
        }
        assertEquals(1, firstStarts)
        assertEquals(2, secondAttempts)
    }

    @Test
    fun storageAndRemovalPrecedeRecoveryAndObservers() =
        runTest {
            val calls = mutableListOf<String>()
            val startup =
                WearStartup(
                    backgroundScope,
                    { calls += "storage" },
                    { calls += "removal" },
                    { calls += "recording" },
                    { calls += "observers" },
                )
            startup.start()
            runCurrent()
            assertEquals(listOf("storage", "removal", "recording", "observers"), calls)
            assertTrue(startup.awaitReady())
        }

    @Test
    fun slowRecordingRecoveryDoesNotHoldTheWatchScreenClosed() =
        runTest {
            val recovery = CompletableDeferred<Unit>()
            val calls = mutableListOf<String>()
            val startup =
                WearStartup(
                    backgroundScope,
                    { calls += "storage" },
                    { calls += "removal" },
                    {
                        calls += "recording"
                        recovery.await()
                    },
                    { calls += "observers" },
                )

            startup.start()
            runCurrent()

            assertIs<WearStartupState.Ready>(startup.state.value)
            assertTrue(startup.awaitReady())
            assertEquals(listOf("storage", "removal", "recording"), calls)
            recovery.complete(Unit)
            runCurrent()
            assertEquals(listOf("storage", "removal", "recording", "observers"), calls)
        }

    @Test
    fun loadingDoesNotReleaseColdEntryCallersOrStartObservers() =
        runTest {
            val storage = CompletableDeferred<Unit>()
            var observing = false
            val startup = WearStartup(backgroundScope, { storage.await() }, {}, {}, { observing = true })
            startup.start()
            val waiter = async { startup.awaitReady() }
            runCurrent()
            assertFalse(waiter.isCompleted)
            assertFalse(observing)
            storage.complete(Unit)
            runCurrent()
            assertTrue(waiter.await())
        }

    @Test
    fun failedRemovalStaysLoadingAndRetriesByItself() =
        runTest {
            var attempts = 0
            var recordingRecovery = false
            var observing = false
            val startup =
                WearStartup(
                    backgroundScope,
                    {},
                    {
                        attempts++
                        check(attempts > 1)
                    },
                    { recordingRecovery = true },
                    { observing = true },
                    firstRetryDelay = 1.seconds,
                )
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Loading>(startup.state.value)
            assertFalse(recordingRecovery)
            assertFalse(observing)
            advanceTimeBy(1_001)
            runCurrent()
            assertTrue(startup.awaitReady())
            assertEquals(2, attempts)
            assertTrue(recordingRecovery)
            assertTrue(observing)
        }

    @Test
    fun retriesKeepGoingWithGrowingBackoffUntilStorageOpens() =
        runTest {
            var opens = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    {
                        opens++
                        check(opens > 4)
                    },
                    {},
                    {},
                    {},
                    firstRetryDelay = 1.seconds,
                    maxRetryDelay = 2.seconds,
                )
            startup.start()
            runCurrent()
            // Waits 1 s, then 2 s, then 2 s (capped) between attempts.
            advanceTimeBy(1_001)
            runCurrent()
            assertEquals(2, opens)
            advanceTimeBy(2_001)
            runCurrent()
            assertEquals(3, opens)
            advanceTimeBy(2_001)
            runCurrent()
            assertEquals(4, opens)
            assertIs<WearStartupState.Loading>(startup.state.value)
            advanceTimeBy(2_001)
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
        }

    @Test
    fun repeatedColdEntriesShareOneAttemptAndNeverRestartReadyObservers() =
        runTest {
            var opens = 0
            val storage = CompletableDeferred<Unit>()
            val startup =
                WearStartup(backgroundScope, {
                    opens++
                    storage.await()
                }, {}, {}, {})
            repeat(3) { startup.start() }
            runCurrent()
            assertEquals(1, opens)
            storage.complete(Unit)
            runCurrent()
            startup.start()
            runCurrent()
            assertEquals(1, opens)
        }

    @Test
    fun foregroundReturnRetriesAtOnceWithoutWaitingOutTheBackoff() =
        runTest {
            var opens = 0
            var observers = 0
            val startup =
                WearStartup(backgroundScope, {
                    opens++
                    check(opens > 1)
                }, {}, {}, { observers++ }, firstRetryDelay = 30.seconds)
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Loading>(startup.state.value)
            assertEquals(0, observers)
            // MainActivity.onStart uses this same idempotent entry point after unlock/foreground return.
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(2, opens)
            assertEquals(1, observers)
        }

    @Test
    fun repeatedForegroundReturnsDuringStorageOpenRemainSingleFlight() =
        runTest {
            var opens = 0
            val available = CompletableDeferred<Unit>()
            val startup =
                WearStartup(backgroundScope, {
                    opens++
                    available.await()
                }, {}, {}, {})
            repeat(4) {
                startup.start()
                runCurrent()
            }
            assertEquals(1, opens)
            assertIs<WearStartupState.Loading>(startup.state.value)
            available.complete(Unit)
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            startup.start()
            runCurrent()
            assertEquals(1, opens)
        }

    @Test
    fun stalledStorageIsAbandonedAfterTheAttemptTimeoutAndRetried() =
        runTest {
            var opens = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = {
                        opens++
                        if (opens == 1) awaitCancellation()
                    },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    attemptTimeout = 5.seconds,
                    firstRetryDelay = 1.seconds,
                )

            startup.start()
            runCurrent()
            assertIs<WearStartupState.Loading>(startup.state.value)

            advanceTimeBy(5_001)
            runCurrent()
            assertIs<WearStartupState.Loading>(startup.state.value)

            advanceTimeBy(1_001)
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(2, opens)
        }

    @Test
    fun stalledRemovalNeverLeavesLoading() =
        runTest {
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = {},
                    restoreRemoval = { awaitCancellation() },
                    recoverRecording = {},
                    startObservers = {},
                    attemptTimeout = 5.seconds,
                )

            startup.start()
            advanceTimeBy(60_000)
            runCurrent()
            assertIs<WearStartupState.Loading>(startup.state.value)
        }

    @Test
    fun aFullWatchShowsStorageFullAndOpensWhenThePersonComesBackWithRoom() =
        runTest {
            var full = true
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { if (full) throw FakeSQLiteFullException() },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                )
            startup.start()
            runCurrent()
            assertIs<WearStartupState.StorageFull>(startup.state.value)
            // It waits for the person, not a timer.
            advanceTimeBy(10 * 60_000)
            runCurrent()
            assertIs<WearStartupState.StorageFull>(startup.state.value)

            full = false
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(0, setAsides)
        }

    @Test
    fun aFullWatchReleasesItsReserveAndOpensWithoutAskingThePerson() =
        runTest {
            var free = 0L
            var frees = 0
            val states = mutableListOf<WearStartupState>()
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { if (free < 32_768) throw FakeSQLiteFullException() },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    freeSpace = {
                        frees++
                        free += 4L * 1024 * 1024
                        true
                    },
                )
            backgroundScope.launch { startup.state.collect { states += it } }
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(1, frees)
            assertTrue(states.none { it is WearStartupState.StorageFull })
        }

    @Test
    fun aFullWatchWithNothingLeftToFreeShowsStorageFullOnce() =
        runTest {
            var frees = 0
            var reserve = true
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { throw FakeSQLiteFullException() },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    freeSpace = {
                        frees++
                        reserve.also { reserve = false }
                    },
                )
            startup.start()
            runCurrent()
            assertIs<WearStartupState.StorageFull>(startup.state.value)
            // One release that freed space, one that found nothing: no loop.
            assertEquals(2, frees)
        }

    @Test
    fun aJournalFromANewerVersionAsksForAnUpdateAndNeverSetsItAside() =
        runTest {
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = {
                        throw app.logdate.client.database
                            .NewerDatabaseVersionException(99, 1)
                    },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                )
            startup.start()
            runCurrent()
            assertIs<WearStartupState.NeedsUpdate>(startup.state.value)
            startup.start()
            runCurrent()
            assertIs<WearStartupState.NeedsUpdate>(startup.state.value)
            assertEquals(0, setAsides)
        }

    @Test
    fun anUnreadableJournalIsSetAsideOnceAndANewOneOpensAtOnce() =
        runTest {
            var setAside = false
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { if (!setAside) throw JournalCheckFailedException("*** in database main ***") },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        setAside = true
                        true
                    },
                    firstRetryDelay = 30.seconds,
                )
            startup.start()
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(1, setAsides)
        }

    @Test
    fun aBusyJournalIsTriedThreeTimesBeforeItIsSetAside() =
        runTest {
            var opens = 0
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = {
                        opens++
                        if (setAsides == 0) throw FakeSQLiteDatabaseLockedException()
                    },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                    firstRetryDelay = 1.seconds,
                )
            startup.start()
            runCurrent()
            advanceTimeBy(1_001)
            runCurrent()
            assertEquals(0, setAsides)
            advanceTimeBy(2_001)
            runCurrent()
            assertEquals(1, setAsides)
            assertEquals(4, opens)
            assertIs<WearStartupState.Ready>(startup.state.value)
        }

    @Test
    fun aSlowOpenNeverSetsTheJournalAside() =
        runTest {
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { awaitCancellation() },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                    attemptTimeout = 5.seconds,
                )
            startup.start()
            advanceTimeBy(10 * 60_000)
            runCurrent()
            assertEquals(0, setAsides)
            assertIs<WearStartupState.Loading>(startup.state.value)
        }

    @Test
    fun aRemovalThatCanNotFinishYetNeverSetsTheJournalAside() =
        runTest {
            var removals = 0
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = {},
                    restoreRemoval = {
                        removals++
                        check(removals > 2)
                    },
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                    firstRetryDelay = 1.seconds,
                )
            startup.start()
            advanceTimeBy(60_000)
            runCurrent()
            assertIs<WearStartupState.Ready>(startup.state.value)
            assertEquals(0, setAsides)
        }

    @Test
    fun aNewJournalThatAlsoFailsIsNotSetAsideAgain() =
        runTest {
            var setAsides = 0
            val startup =
                WearStartup(
                    backgroundScope,
                    openStorage = { error("disk failing") },
                    restoreRemoval = {},
                    recoverRecording = {},
                    startObservers = {},
                    setAsideJournal = {
                        setAsides++
                        true
                    },
                    firstRetryDelay = 1.seconds,
                )
            startup.start()
            advanceTimeBy(10 * 60_000)
            runCurrent()
            assertEquals(1, setAsides)
            assertIs<WearStartupState.Loading>(startup.state.value)
        }

    /** Same simple names as Android's SQLite exceptions, which is how startup recognises them. */
    private class FakeSQLiteFullException : RuntimeException("database or disk is full (code 13 SQLITE_FULL)")

    private class FakeSQLiteDatabaseLockedException : RuntimeException("database is locked (code 5 SQLITE_BUSY)")
}
