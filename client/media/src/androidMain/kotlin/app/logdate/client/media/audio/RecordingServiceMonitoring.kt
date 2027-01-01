package app.logdate.client.media.audio

import android.media.AudioRouting
import android.media.MediaRecorder
import android.os.Build
import app.logdate.client.media.audio.AudioRecordingService.Companion.DURATION_TICK_MS
import app.logdate.client.media.audio.AudioRecordingService.Companion.LEVEL_POLL_INTERVAL_MS
import app.logdate.client.media.audio.AudioRecordingService.Companion.MAX_AMPLITUDE
import app.logdate.client.media.device.AndroidAudioRouteDevices
import app.logdate.client.media.device.MediaDeviceKind
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Polls the input level and advances the elapsed time while the recorder runs. */
internal fun AudioRecordingService.monitorRecording(captureFile: File) {
    val generation = sessionGeneration
    serviceScope.launch {
        val progress = openCaptureProgress(captureFile)
        try {
            while (mutableRecordingState.value.isRecording && sessionGeneration == generation) {
                if (!isPaused) {
                    if (options.holdWakeLock && android.os.SystemClock.elapsedRealtime() - wakeLockAcquiredAt >= 15 * 60_000L) {
                        acquireWakeLock()
                    }
                    val level = readAudioLevel()
                    mutableRecordingState.update { it.copy(audioLevel = level ?: 0f) }
                    val elapsedMs = android.os.SystemClock.elapsedRealtime()
                    val capturedMs = capturedAudioDuration(progress, elapsedMs)
                    val quietLongEnough =
                        options.quietSave && observeQuiet(level.takeIf { capturedMs != null }, elapsedMs, capturedMs ?: 0L)
                    if (quietLongEnough && stopInQuiet(generation)) break
                }
                delay(LEVEL_POLL_INTERVAL_MS)
            }
        } finally {
            progress?.close()
        }
    }
    serviceScope.launch {
        var elapsedTimeSeconds = 0
        while (mutableRecordingState.value.isRecording && sessionGeneration == generation) {
            delay(DURATION_TICK_MS)
            if (sessionGeneration != generation || !mutableRecordingState.value.isRecording) break
            if (!isPaused) {
                elapsedTimeSeconds++
            }
            mutableRecordingState.update { it.copy(durationSeconds = elapsedTimeSeconds) }
        }
    }
}

/** Returns true once it has been quiet for long enough to stop, and counts down to it before that. */
private fun AudioRecordingService.observeQuiet(
    level: Float?,
    elapsedMs: Long,
    capturedMs: Long,
): Boolean =
    synchronized(recorderLock) {
        if (keepsRecordingInQuiet || isPaused) return@synchronized false
        val quietLongEnough =
            quietSaveDetector.observe(level, elapsedMs, mutableRecordingState.value.routedInputDeviceId, capturedAudioMs = capturedMs)
        publishQuietStop(quietSaveDetector.secondsUntilStop())
        quietLongEnough
    }

/** Saves the recording. Returns false when someone chose to keep recording, or paused, just before. */
private fun AudioRecordingService.stopInQuiet(generation: Int): Boolean =
    synchronized(recorderLock) {
        val isCurrent = sessionGeneration == generation && mutableRecordingState.value.isRecording
        if (isCurrent && (isPaused || keepsRecordingInQuiet)) return@synchronized false
        if (isCurrent) {
            mutableRecordingState.update { it.copy(quietSaveTriggered = true) }
            stopRecordingLocked()
        }
        true
    }

/**
 * Keeps this recording going through any amount of quiet. Someone who records a place that is quiet
 * wants the quiet.
 */
internal fun AudioRecordingService.keepRecordingInQuiet(): Boolean =
    synchronized(recorderLock) {
        if (!mutableRecordingState.value.isRecording) return@synchronized false
        keepsRecordingInQuiet = true
        quietSaveDetector.reset()
        publishQuietStop(null)
        true
    }

/** The notification counts down by itself, so it changes only when the countdown starts or ends. */
private fun AudioRecordingService.publishQuietStop(seconds: Int?) {
    val before = mutableRecordingState.value.quietStopInSeconds
    if (before == seconds) return
    mutableRecordingState.update { it.copy(quietStopInSeconds = seconds) }
    if ((before == null) == (seconds == null) || isPaused) return
    notificationHandler.updateRecordingNotification(
        isRecording = true,
        startTimeMillis = recordingStartTime,
        recordedMillis = recordedMillis(),
        quietStopInSeconds = seconds,
    )
}

private fun AudioRecordingService.readAudioLevel(): Float? =
    try {
        synchronized(recorderLock) {
            val recorder = mediaRecorder
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recorder?.activeRecordingConfiguration?.isClientSilenced == true) {
                null
            } else {
                recorder?.maxAmplitude?.let { (it / MAX_AMPLITUDE).coerceIn(0f, 1f) }
            }
        }
    } catch (error: Exception) {
        Napier.e("Error getting audio level", error)
        null
    }

private fun AudioRecordingService.openCaptureProgress(file: File): AdtsRecordingProgress? =
    if (!options.quietSave || !options.crashSafe) {
        null
    } else {
        try {
            AdtsRecordingProgress(file)
        } catch (error: Exception) {
            Napier.e("Could not read encoded recording progress", error)
            null
        }
    }

private fun AudioRecordingService.capturedAudioDuration(
    progress: AdtsRecordingProgress?,
    elapsedMs: Long,
): Long? =
    if (!options.crashSafe || !options.quietSave) {
        elapsedMs
    } else {
        try {
            progress?.capturedDurationMs()
        } catch (error: Exception) {
            Napier.e("Could not read encoded recording progress", error)
            null
        }
    }

internal fun AudioRecordingService.createRecorder(
    file: File,
    inputDeviceId: String?,
): MediaRecorder {
    val recorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    return recorder.apply {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(if (options.crashSafe) MediaRecorder.OutputFormat.AAC_ADTS else MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setOutputFile(file.absolutePath)
        setAudioEncodingBitRate(128000)
        setAudioSamplingRate(44100)
        if (options.maxDurationMs > 0) setMaxDuration(options.maxDurationMs.toInt())
        setOnInfoListener { _, what, _ -> onRecorderInfo(what) }
        setOnErrorListener { _, what, extra -> onRecorderError(what, extra) }
        if (inputDeviceId != null || AndroidAudioRouteDevices.getPreferredInputDeviceId(this@createRecorder) != null) {
            applyPreferredInputDevice(inputDeviceId)
        }
        addOnRoutingChangedListener(
            AudioRouting.OnRoutingChangedListener { routing ->
                synchronized(recorderLock) {
                    if (routing === mediaRecorder && mutableRecordingState.value.isRecording) publishInputRoute(this)
                }
            },
            null,
        )
    }
}

internal fun AudioRecordingService.publishInputRoute(recorder: MediaRecorder) {
    try {
        val deviceId = recorder.routedDevice?.let { AndroidAudioRouteDevices.deviceKey(it, MediaDeviceKind.AUDIO_INPUT) }
        mutableRecordingState.update { state ->
            state.copy(routedInputDeviceId = deviceId ?: state.routedInputDeviceId.takeIf { state.isPaused })
        }
    } catch (e: Exception) {
        Napier.w("Could not verify the recording microphone route", e)
    }
}
