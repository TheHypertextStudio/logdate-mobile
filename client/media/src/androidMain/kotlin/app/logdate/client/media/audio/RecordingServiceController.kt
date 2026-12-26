package app.logdate.client.media.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The recording manager's view of [AudioRecordingService].
 *
 * Everything that touches the Android service (starting it in the foreground, binding,
 * calling through the binder, tearing it down) lives behind this interface so the
 * manager's session state machine can be exercised without a device.
 */
interface RecordingServiceController {
    fun configureQuietSave(enabled: Boolean) = Unit

    /**
     * Live state mirrored from the bound service. Null while no service is bound, which
     * includes the window between [start] and the service connecting.
     */
    val serviceState: StateFlow<RecordingServiceState?>

    /**
     * Starts the foreground service recording to [outputPath] and binds to it.
     *
     * @return false when the service could not be started or the bind was refused. The
     *   caller still owns [shutdown] in that case.
     */
    fun start(
        outputPath: String,
        inputDeviceId: String?,
    ): Boolean

    /**
     * Finalizes the recorder through the binder and returns the recorded file path, or null
     * when the service is not bound, not recording, or failed to finalize the file.
     */
    fun stopRecordingNow(): String?

    /** Stops the service and releases the binding. Safe to call when nothing is running. */
    fun shutdown()

    fun pause(): Boolean

    fun resume(): Boolean

    /** Turns quiet stopping off for the recording that is running. */
    fun keepRecordingInQuiet(): Boolean = false

    fun updatePreferredInputDevice(inputDeviceId: String?)
}

/**
 * Opt-in behavior for one recording session. The defaults leave the service exactly as the
 * phone editor uses it; the watch turns these on.
 *
 * @property maxDurationMs The recorder finalizes the file and ends the session at this length,
 *   or never when 0.
 * @property pauseOnInterruption Pause when another app or a call takes audio focus.
 * @property holdWakeLock Keep the CPU awake while recording so a dozing device does not drop audio.
 * @property crashSafe Write the recording as raw AAC and wrap it into the requested m4a when it
 *   ends, so a process killed mid-recording leaves audio that [CrashSafeRecording] can recover.
 * @property excludeIncompleteFromBackup Keep the recorder's working file under the backup-excluded
 *   audio staging directory and publish it to the media library only after a successful stop.
 */
data class RecordingSessionOptions(
    val maxDurationMs: Long = 0L,
    val pauseOnInterruption: Boolean = false,
    val holdWakeLock: Boolean = false,
    val crashSafe: Boolean = false,
    val excludeIncompleteFromBackup: Boolean = false,
    val quietSave: Boolean = false,
)

/**
 * Production [RecordingServiceController] backed by the app's [AudioRecordingService].
 */
class AndroidRecordingServiceController(
    private val context: Context,
    private val options: RecordingSessionOptions = RecordingSessionOptions(),
) : RecordingServiceController {
    private var quietSave = options.quietSave

    override fun configureQuietSave(enabled: Boolean) {
        quietSave = enabled
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutableServiceState = MutableStateFlow<RecordingServiceState?>(null)
    override val serviceState: StateFlow<RecordingServiceState?> = mutableServiceState.asStateFlow()

    @Volatile
    private var service: AudioRecordingService? = null

    @Volatile
    private var bindRequested = false
    private var mirrorJob: Job? = null

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                binder: IBinder?,
            ) {
                val connected = (binder as? AudioRecordingService.AudioServiceBinder)?.getService()
                if (connected == null) {
                    Napier.e("Recording service connected with an unexpected binder")
                    return
                }
                service = connected
                mirrorJob?.cancel()
                mirrorJob =
                    scope.launch {
                        connected.recordingState.collect { state -> mutableServiceState.value = state }
                    }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                mirrorJob?.cancel()
                mirrorJob = null
                service = null
                mutableServiceState.value = null
            }
        }

    override fun start(
        outputPath: String,
        inputDeviceId: String?,
    ): Boolean =
        try {
            context.startAudioRecordingService(
                outputFilePath = outputPath,
                inputDeviceId = inputDeviceId,
                options = options.copy(quietSave = quietSave),
            )
            bindRequested = true
            val bound = context.bindService(Intent(context, AudioRecordingService::class.java), connection, Context.BIND_AUTO_CREATE)
            if (!bound) Napier.e("Recording service refused the bind request")
            bound
        } catch (e: Exception) {
            Napier.e("Error starting the recording service", e)
            false
        }

    override fun stopRecordingNow(): String? =
        try {
            service?.stopRecording()
        } catch (e: Exception) {
            Napier.e("Error finalizing the recording through the service binder", e)
            null
        }

    override fun shutdown() {
        mirrorJob?.cancel()
        mirrorJob = null
        try {
            context.stopAudioRecordingService()
        } catch (e: Exception) {
            Napier.e("Error stopping the recording service", e)
        }
        if (bindRequested) {
            bindRequested = false
            try {
                context.unbindService(connection)
            } catch (e: Exception) {
                Napier.e("Error unbinding from the recording service", e)
            }
        }
        service = null
        mutableServiceState.value = null
    }

    override fun pause(): Boolean {
        val active = service ?: return false
        active.pauseRecording()
        return active.isRecordingPaused()
    }

    override fun resume(): Boolean {
        val active = service ?: return false
        active.resumeRecording()
        return !active.isRecordingPaused()
    }

    override fun keepRecordingInQuiet(): Boolean = service?.keepRecordingInQuiet() ?: false

    override fun updatePreferredInputDevice(inputDeviceId: String?) {
        service?.updatePreferredInputDevice(inputDeviceId)
    }
}
