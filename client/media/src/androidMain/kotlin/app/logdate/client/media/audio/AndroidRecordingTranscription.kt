package app.logdate.client.media.audio

import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
import app.logdate.client.media.audio.transcription.stopLiveTranscriptionWithHandoff
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal fun AndroidAudioRecordingManager.bindTranscriptionService(service: TranscriptionService) {
    // Every audio block's view model hands over the same app-scoped service. Rebinding
    // it would restart the warm-up and drop the collector mid-refinement for nothing.
    if (service === transcriptionService && transcriptionCollectorJob?.isActive == true) return
    this.transcriptionService = service

    transcriptionWarmUpJob?.cancel()
    transcriptionWarmUpJob =
        scope.launch {
            try {
                // Never compete with an in-flight recording start for CPU or flash I/O.
                recordingStartingFlow.first { !it }
                service.warmUp()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Transcription model warm-up failed", e)
            }
        }

    // This collector lives on the singleton's own scope so a Whisper refinement pass
    // that is still mid-utterance when the editor view model goes away continues to
    // flow through here and gets persisted to the database.
    transcriptionCollectorJob?.cancel()
    val session = activeTranscription
    transcriptionCollectorJob =
        scope.launch {
            service.getTranscriptionFlow().collectLatest { result ->
                onTranscriptionResult(result, session)
            }
        }
}

internal fun AndroidAudioRecordingManager.onTranscriptionResult(
    result: TranscriptionResult,
    session: ActiveTranscriptionSession,
) {
    if (result is TranscriptionResult.Success && !session.inputHealth.isHealthy) return
    if (result is TranscriptionResult.Error && result.reason == TranscriptionFailure.AudioError) {
        session.inputHealth.isHealthy = false
    }
    if (result is TranscriptionResult.Success) {
        scheduleTranscriptPersistence(result, session.noteId, session.ownership)
    }
    if (session.noteId != sessionTargetNoteId) return
    when (result) {
        is TranscriptionResult.Success -> {
            transcriptionFlow.value = result.text
            structuredTranscriptionFlow.value = result
        }

        is TranscriptionResult.Error -> {
            Napier.e("Transcription error: ${result.reason}")
            if (result.reason != TranscriptionFailure.PersistenceError) {
                session.markLiveDegraded()
            }
            structuredTranscriptionFlow.value = result
        }

        is TranscriptionResult.InProgress,
        TranscriptionResult.Cancelled,
        -> {
            structuredTranscriptionFlow.value = result
        }
    }
}

internal fun AndroidAudioRecordingManager.updateTranscriptionInput(
    deviceId: String?,
    verifyActiveInput: Boolean = false,
) = transcriptionInputRouter.update(transcriptionService, deviceId, verifyActiveInput)

internal suspend fun AndroidAudioRecordingManager.startLiveTranscription() {
    val service = transcriptionService
    if (service == null) {
        structuredTranscriptionFlow.value = TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
        return
    }
    try {
        // A previous session whose speech model was still loading may still be stopping.
        transcriptionFinishJob?.join()
        if (transcriptionSessionInitialized) service.cancelTranscription()
        transcriptionCollectorJob?.cancelAndJoin()
        val session = activeTranscription
        val results = service.getTranscriptionFlow()
        val outgoingReplayCount = results.replayCache.size
        transcriptionCollectorJob =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                results.drop(outgoingReplayCount).collectLatest { result ->
                    onTranscriptionResult(result, session)
                }
            }
        transcriptionSessionInitialized = true
        service.resetTranscription()
        if (service.supportsLiveTranscription) {
            updateTranscriptionInput(
                serviceController.serviceState.value?.routedInputDeviceId ?: audioRouteRepository.requestedInputDeviceIds.first(),
            )
            applyLiveStart(session, service.startLiveTranscription())
            updateTranscriptionInput(
                serviceController.serviceState.value?.routedInputDeviceId ?: audioRouteRepository.requestedInputDeviceIds.first(),
                verifyActiveInput = true,
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.e("Transcription failed to start; audio recording will continue", e)
        structuredTranscriptionFlow.value = TranscriptionResult.Error(TranscriptionFailure.Unknown)
    }
}

internal fun AndroidAudioRecordingManager.applyLiveStart(
    session: ActiveTranscriptionSession,
    start: TranscriptionStartResult,
) {
    when (start) {
        TranscriptionStartResult.Started,
        TranscriptionStartResult.AlreadyRunning,
        -> {
            session.markLiveStarted()
        }

        is TranscriptionStartResult.Failed -> {
            structuredTranscriptionFlow.value = TranscriptionResult.Error(start.reason)
        }
    }
}

/** One session's transcript teardown, captured when its recording stops. */
internal class TranscriptionFinish(
    val service: TranscriptionService?,
    val filePath: String?,
    val session: ActiveTranscriptionSession,
)

internal suspend fun AndroidAudioRecordingManager.finishTranscription(finish: TranscriptionFinish) {
    val service = finish.service ?: return
    val session = finish.session
    val stopResult =
        if (service.supportsLiveTranscription) {
            try {
                stopLiveTranscriptionWithHandoff(service) { result ->
                    if (session.liveSessionWasHealthy) {
                        if (session.generation == sessionGeneration) {
                            transcriptionFlow.value = result.text
                            structuredTranscriptionFlow.value = result
                        }
                        scheduleTranscriptPersistence(result, session.noteId, session.ownership)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Transcription failed while stopping; recovering from the recorded file", e)
                TranscriptionResult.Error(TranscriptionFailure.Unknown)
            }
        } else {
            TranscriptionResult.Error(TranscriptionFailure.NotSupported)
        }

    // File transcription is the recovery path when a live session could not start or
    // terminated with an error. A healthy live session already produced the transcript.
    val needsFileRecovery = !session.liveSessionWasHealthy || stopResult is TranscriptionResult.Error
    val filePath = finish.filePath
    if (needsFileRecovery && service.supportsFileTranscription && filePath != null) {
        scope.launch {
            val result =
                try {
                    service.transcribeAudioFile(filePath)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Napier.e("File transcription recovery failed for ${session.noteId}", e)
                    TranscriptionResult.Error(TranscriptionFailure.Unknown)
                }
            if (result is TranscriptionResult.Success) {
                scheduleTranscriptPersistence(result, session.noteId, session.ownership)
            }
            if (session.generation == sessionGeneration && sessionTargetNoteId == session.noteId) {
                if (result is TranscriptionResult.Success) transcriptionFlow.value = result.text
                structuredTranscriptionFlow.value = result
            }
        }
    }
}

/**
 * Writes a transcription result to the repository under its captured
 * session note ID, so the polished text survives the
 * editor view model and is visible to any later viewer that loads the
 * note. Skipped when no note id was supplied to [startRecording] (e.g.
 * Wear OS, tests).
 *
 * Status is COMPLETED once refinement finishes (or when refinement
 * isn't running because the Whisper model isn't on device); it's
 * IN_PROGRESS while utterances are still being rewritten so any UI
 * observing the note can show the right state.
 */
internal suspend fun AndroidAudioRecordingManager.persistRefinedTranscript(
    result: TranscriptionResult.Success,
    noteId: Uuid,
    transcriptSession: TranscriptSessionHandle.Pending,
) {
    val session = transcriptSession.await() ?: return
    if (!transcriptWriter.persist(result, session)) {
        Napier.e("Transcript persistence exhausted retries for $noteId")
        if (noteId == sessionTargetNoteId) {
            structuredTranscriptionFlow.value = TranscriptionResult.Error(TranscriptionFailure.PersistenceError)
        }
    }
}

internal fun AndroidAudioRecordingManager.scheduleTranscriptPersistence(
    result: TranscriptionResult.Success,
    noteId: Uuid? = sessionTargetNoteId,
    transcriptSession: TranscriptSessionHandle = activeTranscription.ownership,
) {
    if ((result.text.isBlank() && !result.isFinal) || noteId == null || transcriptSession !is TranscriptSessionHandle.Pending) return
    // The active note is saved after recording stops; completed older sessions can
    // already persist while a new recording runs.
    if (recordingStateFlow.value && noteId == sessionTargetNoteId) return
    synchronized(transcriptPersistenceLock) {
        transcriptPersistenceJobs.remove(noteId)?.cancel()
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                persistRefinedTranscript(result, noteId, transcriptSession)
            }
        transcriptPersistenceJobs[noteId] = job
        job.invokeOnCompletion {
            synchronized(transcriptPersistenceLock) {
                if (transcriptPersistenceJobs[noteId] === job) transcriptPersistenceJobs.remove(noteId)
            }
        }
        job.start()
    }
}

internal fun AndroidAudioRecordingManager.launchTranscriptSession(
    noteId: Uuid,
    path: String,
): TranscriptSessionHandle.Pending =
    TranscriptSessionHandle.Pending(
        scope.async {
            try {
                transcriptWriter.begin(noteId, path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Could not capture recording transcript ownership; file recovery remains available", e)
                null
            }
        },
    )
