package app.logdate.wear.v2.mark

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.client.database.entities.moments.MarkedMomentEntity
import app.logdate.ui.platform.LogDateHaptics
import app.logdate.wear.capture.WatchRemovedException
import app.logdate.wear.launch.JournalFault
import app.logdate.wear.launch.journalFaultOf
import app.logdate.wear.v2.permissions.PermissionPrompts
import app.logdate.wear.v2.permissions.WatchPermission
import app.logdate.wear.v2.retry.QUICK_ATTEMPTS
import app.logdate.wear.v2.retry.retryDelay
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * What Today says after Mark. Each failure has one cause: [STORAGE_FULL] when the watch has no room,
 * and [FAILED] only when the journal's storage kept failing writes after it opened and passed its
 * check, through every retry. A watch being removed shows nothing: its captures are erased anyway.
 */
enum class MarkFeedback {
    NONE,
    MARKED,
    STORAGE_FULL,
    FAILED,
}

/**
 * Mark from Today. The mark is saved at once and confirmed with a haptic and "Moment marked"; the
 * place and heart rate follow on [applicationScope], so they finish even if the screen goes away.
 * The first mark asks for the heart rate permission, once.
 */
class MarkViewModel(
    private val markMoment: MarkMomentUseCase,
    private val haptics: LogDateHaptics,
    private val permissions: PermissionPrompts,
    private val applicationScope: CoroutineScope,
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val mutableFeedback = MutableStateFlow(MarkFeedback.NONE)
    private val permissionRequestChannel = Channel<WatchPermission>(Channel.BUFFERED)
    private var waitingForHeartRate: MarkedMomentEntity? = null

    val feedback: StateFlow<MarkFeedback> = mutableFeedback.asStateFlow()

    /** Permissions the screen should ask for now. */
    val permissionRequests: Flow<WatchPermission> = permissionRequestChannel.receiveAsFlow()

    fun mark() {
        viewModelScope.launch {
            val mark = saveMark() ?: return@launch
            haptics.momentMarked()
            mutableFeedback.value = MarkFeedback.MARKED
            if (permissions.takeOptionalPrompt(WatchPermission.HEART_RATE)) {
                waitingForHeartRate = mark
                permissionRequestChannel.trySend(WatchPermission.HEART_RATE)
                return@launch
            }
            enrichLater(mark)
        }
    }

    /** The heart rate request was answered; the mark waiting for it is filled in either way. */
    fun onPermissionResult(permission: WatchPermission) {
        if (permission != WatchPermission.HEART_RATE) return
        val mark = waitingForHeartRate ?: return
        waitingForHeartRate = null
        enrichLater(mark)
    }

    fun dismissFeedback() {
        mutableFeedback.value = MarkFeedback.NONE
    }

    /** Saves the mark, trying again only after a storage failure; the retries keep its time and id. */
    private suspend fun saveMark(): MarkedMomentEntity? {
        val capturedAt = clock.now()
        val markId = Uuid.random()
        var attempt = 0L
        while (true) {
            val failure =
                try {
                    return markMoment.mark(capturedAt = capturedAt, markId = markId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WatchRemovedException) {
                    Napier.w("A mark isn't stored: this watch is being removed", e)
                    return null
                } catch (e: Exception) {
                    e
                }
            val full = journalFaultOf(failure) == JournalFault.STORAGE_FULL
            if (!full && attempt < QUICK_ATTEMPTS - 1) {
                Napier.w("Couldn't save a mark yet; trying again", failure)
                delay(retryDelay(attempt++))
                continue
            }
            Napier.e("Couldn't save a mark${if (full) ": the watch is out of space" else ""}", failure)
            haptics.actionRejected()
            mutableFeedback.value = if (full) MarkFeedback.STORAGE_FULL else MarkFeedback.FAILED
            return null
        }
    }

    private fun enrichLater(mark: MarkedMomentEntity) {
        applicationScope.launch {
            try {
                markMoment.enrich(mark)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Couldn't add the place or heart rate to mark ${mark.id}", e)
            }
        }
    }
}
