package app.logdate.client.media.audio

import android.content.Context
import android.content.Intent
import app.logdate.client.text.UiText

/** Starts the foreground audio recording service with the requested session options. */
fun Context.startAudioRecordingService(
    outputFilePath: String? = null,
    inputDeviceId: String? = null,
    options: RecordingSessionOptions = RecordingSessionOptions(),
) {
    val intent =
        Intent(this, AudioRecordingService::class.java).apply {
            action = AudioRecordingService.SERVICE_ACTION_START
            if (outputFilePath != null) {
                putExtra(AudioRecordingService.EXTRA_OUTPUT_PATH, outputFilePath)
            }
            if (inputDeviceId != null) {
                putExtra(AudioRecordingService.EXTRA_INPUT_DEVICE_ID, inputDeviceId)
            }
            putExtra(AudioRecordingService.EXTRA_MAX_DURATION_MS, options.maxDurationMs)
            putExtra(AudioRecordingService.EXTRA_PAUSE_ON_INTERRUPTION, options.pauseOnInterruption)
            putExtra(AudioRecordingService.EXTRA_HOLD_WAKE_LOCK, options.holdWakeLock)
            putExtra(AudioRecordingService.EXTRA_CRASH_SAFE, options.crashSafe)
            putExtra(AudioRecordingService.EXTRA_EXCLUDE_INCOMPLETE_FROM_BACKUP, options.excludeIncompleteFromBackup)
            putExtra(AudioRecordingService.EXTRA_QUIET_SAVE, options.quietSave)
        }
    startForegroundService(intent)
}

/** Stops the foreground audio recording service. */
fun Context.stopAudioRecordingService() {
    val intent =
        Intent(this, AudioRecordingService::class.java).apply {
            action = AudioRecordingService.SERVICE_ACTION_STOP
        }
    stopService(intent)
}

/** Represents the current state of the recording service. */
data class RecordingServiceState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    /** True when the pause came from losing audio focus (a call, another app) rather than the user. */
    val pausedByInterruption: Boolean = false,
    val startTime: Long = 0,
    val durationSeconds: Int = 0,
    val audioLevel: Float = 0f,
    val routedInputDeviceId: String? = null,
    /** Why the recorder could not use the requested microphone, shown beside the microphone picker. */
    val inputRoutingError: UiText? = null,
    val recordedFilePath: String? = null,
    /** What went wrong when the recorder failed, for logs. The person sees the editor's own message. */
    val failureMessage: String? = null,
    /** Why the last start failed, so a client can handle each reason on its own; null after a start. */
    val startProblem: RecordingStartProblem? = null,
    val quietSaveTriggered: Boolean = false,
    /** Seconds until the quiet stops this recording, or null while it is not about to. */
    val quietStopInSeconds: Int? = null,
)

/** Why the recording service couldn't start recording. */
enum class RecordingStartProblem {
    /** The platform refused the foreground service, which happens only while the app isn't in front. */
    NOT_ALLOWED,

    /** The recorder couldn't create or open its file. */
    CANT_WRITE,

    /** The platform refused the microphone to a configured recorder, as during a call. */
    MICROPHONE_BUSY,
}

private const val MAX_CAUSE_CHAIN_DEPTH = 8

/** A file error means the output couldn't be written; any other failure of a configured recorder is the microphone. */
internal fun recordingStartProblemOf(error: Throwable): RecordingStartProblem =
    if (generateSequence(error) { it.cause }.take(MAX_CAUSE_CHAIN_DEPTH).any { it is java.io.IOException }) {
        RecordingStartProblem.CANT_WRITE
    } else {
        RecordingStartProblem.MICROPHONE_BUSY
    }
