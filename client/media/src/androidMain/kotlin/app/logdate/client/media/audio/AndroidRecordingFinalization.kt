package app.logdate.client.media.audio

import app.logdate.client.media.audio.tagging.AudioTaggingResult
import app.logdate.client.repository.audio.AudioTag
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.uuid.Uuid

internal suspend fun AndroidAudioRecordingManager.stopSessionLocked(discardTranscript: Boolean = false): String? {
    if (!recordingStateFlow.value && externallyRecordedPath == null && !serviceEnded) {
        Napier.w("Attempted to stop recording while not recording")
        return null
    }
    // A stop that lands while the transcription session is still spinning up (start and
    // stop tapped in immediate succession) must wait for that setup to settle before
    // tearing it down, or the AudioRecord it is about to open would never get closed. A setup
    // still queued behind the previous session's teardown has opened nothing yet, so it is
    // dropped instead of making this stop wait for that teardown too.
    if (transcriptionFinishJob?.isActive == true) transcriptionStartJob?.cancel()
    try {
        transcriptionStartJob?.join()
    } catch (e: CancellationException) {
        withContext(NonCancellable) { preserveCancelledRecording() }
        throw e
    }
    transcriptionStartJob = null
    serviceStateJob?.cancel()
    serviceStateJob = null
    routeSyncJob?.cancel()
    routeSyncJob = null

    val filePath =
        try {
            finalizeServiceRecording()?.also { persistRecordingDraft(it) }
        } catch (e: Exception) {
            Napier.e("Error finalizing the recording", e)
            null
        } finally {
            serviceController.shutdown()
            serviceEnded = false
            recordingStateFlow.value = false
            recordingPausedFlow.value = false
            audioRouteRepository.updateRecordingInputDevice(null, false)
        }
    externallyRecordedPath = filePath
    if (filePath == null) recordingTarget = null

    val noteId = sessionTargetNoteId
    if (discardTranscript) {
        discardTranscription()
    } else {
        if (filePath != null && noteId != null) {
            runAmbientTagging(filePath, noteId)
        }
        awaitTranscriptionHandoff(launchTranscriptionFinish(filePath))
    }
    return filePath
}

/** Detaches the active recording's transcription session so subsequent recordings start clean. */
internal fun AndroidAudioRecordingManager.detachTranscriptionSession(): ActiveTranscriptionSession {
    val detached = activeTranscription
    activeTranscription = ActiveTranscriptionSession()
    return detached
}

/**
 * Serializes transcription teardown on [AndroidAudioRecordingManager.transcriptionFinishJob] so
 * the next recording's [startLiveTranscription] can join it before reopening the microphone.
 */
private fun AndroidAudioRecordingManager.enqueueTranscriptionTeardown(
    failureMessage: String,
    teardown: suspend () -> Unit,
): Job {
    val previous = transcriptionFinishJob
    val job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            previous?.join()
            try {
                teardown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e(failureMessage, e)
            }
        }
    transcriptionFinishJob = job
    return job
}

/**
 * Drops live transcription when a recording is restarted so the previous take's audio
 * capture is released in the background without refining, tagging, or saving its transcript.
 */
internal fun AndroidAudioRecordingManager.discardTranscription() {
    val service = transcriptionService
    detachTranscriptionSession().cancelOwnership()
    transcriptionCollectorJob?.cancel()
    transcriptionCollectorJob = null
    enqueueTranscriptionTeardown("Transcription failed to cancel cleanly during restart") {
        service?.cancelTranscription()
    }
}

/**
 * Stops the live transcript on the manager's own scope. The session's state is detached
 * before the first suspension, so a slow finish cannot read the next session's state.
 */
internal fun AndroidAudioRecordingManager.launchTranscriptionFinish(filePath: String?): Job {
    val finish =
        TranscriptionFinish(
            service = transcriptionService,
            filePath = filePath,
            session = detachTranscriptionSession(),
        )
    return enqueueTranscriptionTeardown("Transcription failed to stop cleanly; the recording is kept") {
        finishTranscription(finish)
    }
}

/**
 * Waits briefly for the final transcript so the editor can show it, without letting a speech
 * model that is still loading hold the recording, the editor's exit or the next recording.
 */
internal suspend fun AndroidAudioRecordingManager.awaitTranscriptionHandoff(finish: Job) {
    val settled = withTimeoutOrNull(transcriptionHandoffTimeout) { finish.join() } != null
    if (!settled) {
        Napier.w("Live transcription is still finishing; returning the recording and finishing it in the background")
    }
}

internal suspend fun AndroidAudioRecordingManager.persistRecordingDraft(path: String) {
    if (sessionTargetNoteId == null || recordingDraftSaved) return
    val session = draftSession ?: return
    if (!finalizedFileAvailable(path)) {
        Napier.w("Recording publication is pending; retaining its draft for recovery")
        return
    }
    withContext(NonCancellable) {
        try {
            val savedDraft = session.complete(path, durationFlow.value, quietSaveTriggered)
            if (savedDraft != null) {
                recordingDraftSaved = true
                val source = CrashSafeRecording.inFlightFile(java.io.File(path))
                if (source.exists() && !source.delete()) Napier.w("Saved recording source could not be removed")
                if (quietSaveTriggered) onQuietSave(savedDraft)
            }
        } catch (e: Exception) {
            Napier.e("Recording draft could not be saved; source audio retained for recovery", e)
        }
    }
}

internal suspend fun AndroidAudioRecordingManager.preserveCancelledRecording() {
    transcriptionStartJob?.cancel()
    serviceStateJob?.cancel()
    serviceStateJob = null
    routeSyncJob?.cancel()
    routeSyncJob = null
    try {
        externallyRecordedPath = finalizeServiceRecording()
    } catch (e: Exception) {
        Napier.e("Error preserving a cancelled recording", e)
    } finally {
        serviceController.shutdown()
        recordingStateFlow.value = false
        recordingPausedFlow.value = false
        audioRouteRepository.updateRecordingInputDevice(null, false)
        if (externallyRecordedPath == null) recordingTarget = null
    }
    transcriptionStartJob?.join()
    transcriptionStartJob = null
    detachTranscriptionSession().cancelOwnership()
    try {
        if (transcriptionService?.supportsLiveTranscription == true) {
            transcriptionService?.stopLiveTranscription()
        }
    } catch (e: Exception) {
        Napier.e("Error releasing transcription after a cancelled stop", e)
    }
}

/**
 * Asks the bound service to finalize the file. When the service already ended the
 * session on its own, the path it reported then is used instead.
 */
internal fun AndroidAudioRecordingManager.finalizeServiceRecording(): String? {
    val stopped = serviceController.stopRecordingNow()
    if (stopped != null) return stopped
    val snapshot = serviceController.serviceState.value
    val reported = snapshot?.recordedFilePath ?: externallyRecordedPath
    if (reported == null) {
        Napier.e("Recording produced no file: ${snapshot?.failureMessage ?: "service not bound"}")
    }
    return reported
}

/**
 * Streams the recorded file through the on-device ambient sound tagger
 * and persists each cumulative result to the audio tag repository under
 * [noteId]. The tagger emits progressively as windows complete, so the
 * note's tag set in the database fills in over the seconds after the
 * user stops recording. Ambient tagging remains outside the critical path,
 * but unavailable and failed results are logged for diagnosis.
 */
internal fun AndroidAudioRecordingManager.runAmbientTagging(
    audioPath: String,
    noteId: Uuid,
) {
    scope.launch {
        try {
            audioTaggingService.tagAudio(audioPath).collect { result ->
                when (result) {
                    is AudioTaggingResult.Success -> {
                        val domainTags =
                            result.sounds.map { sound ->
                                AudioTag(
                                    noteId = noteId,
                                    soundName = sound.name,
                                    confidence = sound.confidence,
                                    startMs = sound.startMs,
                                    durationMs = sound.durationMs,
                                )
                            }
                        audioTagRepository.replaceTagsForNote(noteId, domainTags)
                    }

                    is AudioTaggingResult.Error -> {
                        Napier.w("Audio tagging failed for $noteId: ${result.message}")
                    }

                    AudioTaggingResult.Unavailable -> {
                        Napier.d("Audio tagging unavailable for $noteId because its optional model is not installed")
                    }
                }
            }
        } catch (e: Exception) {
            Napier.e("Audio tagging coroutine failed for $noteId", e)
        }
    }
}
