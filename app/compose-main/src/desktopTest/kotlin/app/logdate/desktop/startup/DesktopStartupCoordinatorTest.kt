package app.logdate.desktop.startup

import app.logdate.client.database.DesktopJournalInUseException
import app.logdate.client.device.storage.DeviceKeyUnavailableException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopStartupCoordinatorTest {
    private val services = koinApplication()

    @Test
    fun `a journal that opens is opened once`() =
        runTest {
            var opens = 0
            val coordinator =
                DesktopStartupCoordinator {
                    opens++
                    services
                }

            coordinator.open()
            coordinator.open()

            assertEquals(DesktopStartupState.Ready(services), coordinator.state.value)
            assertEquals(1, opens)
        }

    @Test
    fun `the reason is found behind the errors the container wraps it in`() =
        runTest {
            val problems =
                listOf(
                    DeviceKeyUnavailableException("missing") to DesktopStartupProblem.KEY_UNAVAILABLE,
                    DesktopJournalInUseException() to DesktopStartupProblem.ALREADY_OPEN,
                    IllegalStateException("damaged") to DesktopStartupProblem.JOURNAL_UNREADABLE,
                )
            problems.forEach { (failure, problem) ->
                val coordinator = DesktopStartupCoordinator { throw RuntimeException("wrapped", failure) }

                coordinator.open()

                assertEquals(DesktopStartupState.Blocked(problem), coordinator.state.value)
            }
        }

    @Test
    fun `a retry keeps the reason on screen until it opens`() =
        runTest {
            val release = CompletableDeferred<Unit>()
            var attempt = 0
            val coordinator =
                DesktopStartupCoordinator {
                    if (attempt++ == 0) throw DeviceKeyUnavailableException("missing")
                    release.await()
                    services
                }
            coordinator.open()

            val retry = launch { coordinator.open() }
            runCurrent()

            assertEquals(DesktopStartupState.Blocked(DesktopStartupProblem.KEY_UNAVAILABLE, retrying = true), coordinator.state.value)
            release.complete(Unit)
            retry.join()
            assertEquals(DesktopStartupState.Ready(services), coordinator.state.value)
        }

    @Test
    fun `repeated retries never open the journal twice at once`() =
        runTest {
            val release = CompletableDeferred<Unit>()
            var opens = 0
            val coordinator =
                DesktopStartupCoordinator {
                    opens++
                    release.await()
                    services
                }

            val attempts = List(5) { launch { coordinator.open() } }
            runCurrent()

            assertEquals(1, opens)
            release.complete(Unit)
            attempts.forEach { it.join() }
        }

    @Test
    fun `quitting while the journal opens is not reported as a problem`() =
        runTest {
            val coordinator = DesktopStartupCoordinator { throw CancellationException("quit") }

            assertFailsWith<CancellationException> { coordinator.open() }

            assertEquals(DesktopStartupState.Opening, coordinator.state.value)
        }
}
