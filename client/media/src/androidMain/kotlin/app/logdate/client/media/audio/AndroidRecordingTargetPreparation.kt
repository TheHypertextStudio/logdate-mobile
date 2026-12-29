package app.logdate.client.media.audio

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal const val RECORDING_CHECKPOINT_INTERVAL_SECONDS = 30
internal const val MILLIS_PER_SECOND_LONG = 1_000L

internal suspend fun prepareRecordingTarget(
    audioStorage: AudioStorage,
    onTargetReady: suspend (String) -> Boolean,
): AudioRecordingTarget? {
    val target =
        try {
            audioStorage.createRecordingTarget()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e("Could not create a recording target", error)
            return null
        }
    val accepted =
        try {
            onTargetReady(target.path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.e("Could not persist the recording target", error)
            false
        }
    if (accepted) return target
    Napier.w("Recording was not started because its draft target could not be saved")
    return null
}

/**
 * Waits for the service to report that the recorder is running. Returns null when the
 * service reports an error or never connects within [timeout], which covers a
 * foreground start the platform refused and a recorder that failed to prepare.
 */
internal suspend fun awaitRecordingServiceStarted(
    serviceController: RecordingServiceController,
    timeout: Duration,
): RecordingServiceState? {
    val state =
        withTimeoutOrNull(timeout) {
            serviceController.serviceState
                .filterNotNull()
                .first { it.isRecording || it.failureMessage != null }
        }
    return when {
        state == null -> {
            Napier.e("Recording service did not confirm a start within $timeout")
            null
        }

        !state.isRecording -> {
            Napier.e("Recording service failed to start: ${state.failureMessage}")
            null
        }

        else -> {
            state
        }
    }
}
