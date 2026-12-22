package app.logdate.desktop.startup

import app.logdate.client.database.DesktopJournalInUseException
import app.logdate.client.device.storage.DeviceKeyUnavailableException
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import org.koin.core.KoinApplication

/** Why the journal did not open, as far as it changes what the person can do about it. */
internal enum class DesktopStartupProblem { JOURNAL_UNREADABLE, KEY_UNAVAILABLE, ALREADY_OPEN }

internal sealed interface DesktopStartupState {
    data object Opening : DesktopStartupState

    data class Blocked(
        val problem: DesktopStartupProblem,
        val retrying: Boolean = false,
    ) : DesktopStartupState

    data class Ready(
        val services: KoinApplication,
    ) : DesktopStartupState
}

/** Runs [openServices] until it succeeds once, one attempt at a time, and reports why an attempt failed. */
internal class DesktopStartupCoordinator(
    private val openServices: suspend () -> KoinApplication,
) {
    private val mutableState = MutableStateFlow<DesktopStartupState>(DesktopStartupState.Opening)
    val state: StateFlow<DesktopStartupState> = mutableState.asStateFlow()
    private val opening = Mutex()

    /** Tries to open the journal. Does nothing while another attempt is running or once it is open. */
    suspend fun open() {
        if (!opening.tryLock()) return
        val previous = mutableState.value
        try {
            if (previous is DesktopStartupState.Ready) return
            if (previous is DesktopStartupState.Blocked) mutableState.value = previous.copy(retrying = true)
            mutableState.value = DesktopStartupState.Ready(openServices())
        } catch (cancelled: CancellationException) {
            mutableState.value = previous
            throw cancelled
        } catch (failure: Exception) {
            Napier.e("The journal could not be opened at startup", failure)
            mutableState.value = DesktopStartupState.Blocked(problemBehind(failure))
        } finally {
            opening.unlock()
        }
    }
}

/** The dependency container wraps what a service throws while it is created, so the reason can be a cause. */
private fun problemBehind(failure: Throwable): DesktopStartupProblem {
    val causes = generateSequence(failure) { it.cause }.take(MAX_CAUSES).toList()
    return when {
        causes.any { it is DesktopJournalInUseException } -> DesktopStartupProblem.ALREADY_OPEN
        causes.any { it is DeviceKeyUnavailableException } -> DesktopStartupProblem.KEY_UNAVAILABLE
        else -> DesktopStartupProblem.JOURNAL_UNREADABLE
    }
}

/** Far deeper than any real chain; it only stops a chain that refers back to itself. */
private const val MAX_CAUSES = 16
