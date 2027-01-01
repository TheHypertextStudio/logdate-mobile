package app.logdate.client.media.audio

import app.logdate.client.media.audio.tagging.AudioTaggingService
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.repository.audio.AudioTagRepository
import app.logdate.client.repository.transcription.TranscriptionRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * Implementation of AudioRecordingManager for Android.
 *
 * All session transitions run under one mutex on [workDispatcher], off the main thread. A
 * start only reports success once the foreground service confirms the recorder is running,
 * and a stop finalizes the file through the service binder before the service is torn down,
 * so the path handed back always points at a complete recording. The singleton stays usable
 * after any failure: nothing here cancels its scope or releases the shared transcription
 * service.
 */
class AndroidAudioRecordingManager(
    internal val audioStorage: AudioStorage,
    internal val transcriptionRepository: TranscriptionRepository,
    internal val audioTaggingService: AudioTaggingService,
    internal val audioTagRepository: AudioTagRepository,
    internal val audioRouteRepository: AudioRouteRepository,
    internal val serviceController: RecordingServiceController,
    internal val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    internal val startTimeout: Duration = DEFAULT_START_TIMEOUT,
    internal val transcriptionHandoffTimeout: Duration = TRANSCRIPTION_HANDOFF_TIMEOUT,
    internal val draftSession: RecordingDraftLifecycle? = null,
    internal val quietSaveEnabled: suspend () -> Boolean = { false },
    internal val onQuietSave: suspend (Uuid) -> Unit = {},
    internal val finalizedFileAvailable: (String) -> Boolean = { path -> java.io.File(path).let { it.isFile && it.length() > 0 } },
) : AudioRecordingManager {
    internal val scope = CoroutineScope(SupervisorJob() + workDispatcher)
    internal val sessionMutex = Mutex()
    internal val recordingStateFlow = MutableStateFlow(false)
    internal val recordingPausedFlow = MutableStateFlow(false)
    private val quietStopCountdownFlow = MutableStateFlow<Int?>(null)
    internal val audioLevelFlow = MutableStateFlow(0f)
    internal val durationFlow = MutableStateFlow(0L)
    internal val transcriptionFlow = MutableStateFlow<String?>(null)
    internal val structuredTranscriptionFlow = MutableStateFlow<TranscriptionResult?>(null)
    internal val recordingDurationFlow: Flow<Duration> = durationFlow.map { it.milliseconds }

    @Volatile
    internal var transcriptionService: TranscriptionService? = null

    @Volatile
    internal var recordingTarget: AudioRecordingTarget? = null

    @Volatile
    internal var sessionTargetNoteId: Uuid? = null

    @Volatile
    internal var sessionDraftId: Uuid? = null

    /** File the service reported when it ended the session on its own, handed back by the next [stopRecording]. */
    @Volatile
    internal var externallyRecordedPath: String? = null

    /** True while [startSessionLocked] is waiting on the service so an overlapping stop queues behind it. */
    internal val recordingStartingFlow = MutableStateFlow(false)

    @Volatile
    internal var sessionGeneration = 0L

    /** In-flight [startLiveTranscription] call so stop/pause join it before tearing down transcription. */
    internal var transcriptionStartJob: Job? = null

    /** Previous session's teardown, joined by the next session's start so two live sessions never overlap. */
    internal var transcriptionFinishJob: Job? = null
    internal var transcriptionSessionInitialized = false
    internal var serviceStateJob: Job? = null
    internal var quietSaveTriggered = false

    @Volatile
    internal var serviceEnded = false
    internal var recordingDraftSaved = false
    internal var lastCheckpointSeconds = 0
    internal var lastCheckpointPaused = false
    internal var routeSyncJob: Job? = null
    internal val transcriptPersistenceLock = Any()
    internal val transcriptionInputRouter =
        TranscriptionInputRouter {
            structuredTranscriptionFlow.value = TranscriptionResult.Error(TranscriptionFailure.AudioError)
        }
    internal val transcriptPersistenceJobs = mutableMapOf<Uuid, Job>()
    internal var transcriptionCollectorJob: Job? = null
    internal var transcriptionWarmUpJob: Job? = null
    internal val transcriptWriter = RecordingTranscriptWriter(transcriptionRepository)
    internal var activeTranscription: ActiveTranscriptionSession = ActiveTranscriptionSession()
    internal var quietSaveForSession = false

    override val currentRecordingDraftId: Uuid?
        get() = recordingTarget?.let { sessionDraftId }

    override val continuesWithoutEditor: Boolean
        get() = quietSaveForSession && isRecording

    override val isRecording: Boolean
        get() = recordingStateFlow.value

    override val isStartingRecording: Boolean
        get() = recordingStartingFlow.value

    override fun getRecordingStartingFlow(): StateFlow<Boolean> = recordingStartingFlow.asStateFlow()

    override val currentRecordingPath: String?
        get() = recordingTarget?.path

    override val currentRecordingTargetNoteId: Uuid?
        get() = recordingTarget?.let { sessionTargetNoteId }

    override val currentRecordingPaused: Boolean
        get() = recordingPausedFlow.value

    override fun getRecordingPausedFlow(): StateFlow<Boolean> = recordingPausedFlow.asStateFlow()

    override fun getQuietStopCountdownFlow(): StateFlow<Int?> = quietStopCountdownFlow.asStateFlow()

    override fun keepRecordingInQuiet(): Boolean = serviceController.keepRecordingInQuiet()

    override fun getRecordingStateFlow(): StateFlow<Boolean> = recordingStateFlow.asStateFlow()

    override fun setTranscriptionService(service: TranscriptionService) = bindTranscriptionService(service)

    override suspend fun startRecording(targetNoteId: Uuid?): Boolean = startRecording(targetNoteId) { true }

    override suspend fun startRecording(
        targetNoteId: Uuid?,
        onTargetReady: suspend (String) -> Boolean,
    ): Boolean =
        withContext(workDispatcher) {
            sessionMutex.withLock {
                recordingStartingFlow.value = true
                try {
                    startSessionLocked(targetNoteId, onTargetReady)
                } finally {
                    recordingStartingFlow.value = false
                }
            }
        }

    private suspend fun startSessionLocked(
        targetNoteId: Uuid?,
        onTargetReady: suspend (String) -> Boolean,
    ): Boolean {
        if (recordingStateFlow.value || (externallyRecordedPath != null && !recordingDraftSaved)) {
            Napier.w("Attempted to start recording while a session is active or awaiting handoff")
            return false
        }
        val startMark = TimeSource.Monotonic.markNow()
        sessionGeneration++
        sessionDraftId = null
        val target = prepareRecordingTarget(audioStorage, onTargetReady) ?: return false
        val targetMs = startMark.elapsedNow().inWholeMilliseconds
        initializeSessionState(target, targetNoteId)

        var confirmed = false
        var draftMs = 0L
        var serviceMs = 0L
        try {
            val draftMark = TimeSource.Monotonic.markNow()
            if (targetNoteId != null) {
                draftSession?.prepare(targetNoteId, target.path)
                sessionDraftId = draftSession?.draftId
            }
            draftMs = draftMark.elapsedNow().inWholeMilliseconds
            quietSaveForSession = targetNoteId != null && draftSession != null && quietSaveEnabled()
            serviceController.configureQuietSave(quietSaveForSession)
            val serviceMark = TimeSource.Monotonic.markNow()
            val started = serviceController.start(target.path, audioRouteRepository.requestedInputDeviceIds.first())
            // Capture the transcript ownership snapshot concurrently with service startup so Room never delays the mic.
            if (started && targetNoteId != null) {
                activeTranscription =
                    ActiveTranscriptionSession(
                        noteId = targetNoteId,
                        generation = sessionGeneration,
                        ownership = launchTranscriptSession(targetNoteId, target.path),
                        inputHealth = transcriptionInputRouter.health,
                    )
            }
            confirmed = started && awaitRecordingServiceStarted(serviceController, startTimeout) != null
            serviceMs = serviceMark.elapsedNow().inWholeMilliseconds
        } catch (e: TimeoutCancellationException) {
            Napier.e("Timed out preparing recording session", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Could not start the recording service", e)
        } finally {
            if (!confirmed) cleanupFailedSessionStart()
        }
        if (!confirmed) return false
        val totalMs = startMark.elapsedNow().inWholeMilliseconds
        Napier.i("Audio recording started in ${totalMs}ms (target=${targetMs}ms, draft=${draftMs}ms, service=${serviceMs}ms)")
        recordingStateFlow.value = true
        observeService()
        transcriptionStartJob = scope.launch { startLiveTranscription() }
        return true
    }

    private fun initializeSessionState(
        target: AudioRecordingTarget,
        targetNoteId: Uuid?,
    ) {
        recordingTarget = target
        recordingDraftSaved = false
        sessionTargetNoteId = targetNoteId
        externallyRecordedPath = null
        quietSaveTriggered = false
        serviceEnded = false
        lastCheckpointSeconds = 0
        lastCheckpointPaused = false
        transcriptionInputRouter.reset()
        activeTranscription =
            ActiveTranscriptionSession(
                noteId = targetNoteId,
                generation = sessionGeneration,
                inputHealth = transcriptionInputRouter.health,
            )
        transcriptionFlow.value = null
        structuredTranscriptionFlow.value = null
    }

    private suspend fun cleanupFailedSessionStart() {
        detachTranscriptionSession().cancelOwnership()
        try {
            serviceController.shutdown()
        } finally {
            recordingTarget = null
            sessionTargetNoteId = null
            sessionDraftId = null
        }
    }

    private fun observeService() {
        serviceStateJob?.cancel()
        serviceStateJob = scope.launch { serviceController.serviceState.collect { state -> onServiceState(state) } }
        routeSyncJob?.cancel()
        val generation = sessionGeneration
        routeSyncJob =
            observeRecordingInputRoutes(
                scope,
                audioRouteRepository,
                serviceController,
                sessionMutex,
                isCurrentSession = { generation == sessionGeneration && recordingStateFlow.value },
                onInputChanged = { updateTranscriptionInput(it) },
            )
    }

    private fun onServiceState(state: RecordingServiceState?) {
        audioRouteRepository.updateRecordingInputDevice(state?.routedInputDeviceId, state?.isRecording == true, state?.inputRoutingError)
        if (state?.isRecording == true && state.routedInputDeviceId != null) updateTranscriptionInput(state.routedInputDeviceId)
        if (state == null) {
            recordingPausedFlow.value = false
            quietStopCountdownFlow.value = null
            if (recordingStateFlow.value) {
                Napier.w("Recording service went away mid-session")
                recordingStateFlow.value = false
            }
            return
        }
        recordingPausedFlow.value = state.isRecording && state.isPaused
        quietStopCountdownFlow.value = state.quietStopInSeconds.takeIf { state.isRecording && !state.isPaused }
        audioLevelFlow.value = state.audioLevel
        durationFlow.value = state.durationSeconds.toLong() * MILLIS_PER_SECOND_LONG
        maybeCheckpoint(state)
        if (!state.isRecording && recordingStateFlow.value) {
            Napier.d("Recording service stopped on its own; file=${state.recordedFilePath} error=${state.failureMessage}")
            externallyRecordedPath = state.recordedFilePath
            serviceEnded = true
            quietSaveTriggered = state.quietSaveTriggered
            recordingStateFlow.value = false
            if (state.quietSaveTriggered || quietSaveForSession) requestStopRecording()
        }
    }

    private fun maybeCheckpoint(state: RecordingServiceState) {
        val checkpointDue = state.durationSeconds - lastCheckpointSeconds >= RECORDING_CHECKPOINT_INTERVAL_SECONDS
        val pauseChanged = state.isPaused != lastCheckpointPaused
        if (!state.isRecording || (!checkpointDue && !pauseChanged)) return
        lastCheckpointSeconds = state.durationSeconds
        lastCheckpointPaused = state.isPaused
        val generation = sessionGeneration
        scope.launch {
            sessionMutex.withLock {
                if (generation == sessionGeneration && recordingStateFlow.value) {
                    try {
                        recordingTarget?.path?.let { draftSession?.checkpoint(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Napier.e("Recording checkpoint failed; retaining the original audio", e)
                        requestStopRecording()
                    }
                }
            }
        }
    }

    override suspend fun stopRecording(): String? = stopRecordingInternal(discardTranscript = false)

    override suspend fun stopRecordingDiscardingTranscript(): String? = stopRecordingInternal(discardTranscript = true)

    private suspend fun stopRecordingInternal(discardTranscript: Boolean): String? =
        sessionMutex.withLock {
            val filePath = withContext(workDispatcher) { stopSessionLocked(discardTranscript) }
            recordingTarget = null
            externallyRecordedPath = null
            filePath
        }

    override suspend fun pauseRecording(): Boolean =
        withContext(workDispatcher) {
            sessionMutex.withLock {
                if (!recordingStateFlow.value) return@withLock false
                try {
                    transcriptionStartJob?.join()
                    val paused = serviceController.pause()
                    if (paused) transcriptionService?.stopLiveTranscription()
                    paused
                } catch (e: Exception) {
                    Napier.e("Error pausing recording", e)
                    false
                }
            }
        }

    override suspend fun resumeRecording(): Boolean =
        withContext(workDispatcher) {
            sessionMutex.withLock {
                if (!recordingStateFlow.value) return@withLock false
                try {
                    val resumed = serviceController.resume()
                    val requestedInput = audioRouteRepository.requestedInputDeviceIds.first()
                    if (resumed) applyRecordingInputRoute(audioRouteRepository, serviceController, requestedInput)
                    val service = transcriptionService
                    if (resumed && service != null && service.supportsLiveTranscription) {
                        val activeInput = serviceController.serviceState.value?.routedInputDeviceId ?: requestedInput
                        updateTranscriptionInput(activeInput)
                        applyLiveStart(activeTranscription, service.startLiveTranscription())
                        updateTranscriptionInput(activeInput, verifyActiveInput = true)
                    }
                    resumed
                } catch (e: Exception) {
                    Napier.e("Error resuming recording", e)
                    false
                }
            }
        }

    override suspend fun resetTranscription() {
        transcriptionService?.resetTranscription()
        transcriptionFlow.value = null
        structuredTranscriptionFlow.value = null
    }

    override fun getAudioLevelFlow(): Flow<Float> = audioLevelFlow

    override val currentPitch: HeardPitch?
        get() = transcriptionService?.currentPitch

    override fun getRecordingDurationFlow(): Flow<Duration> = recordingDurationFlow

    override fun getTranscriptionFlow(): Flow<String?> = transcriptionFlow

    override fun getStructuredTranscriptionFlow(): Flow<TranscriptionResult> = structuredTranscriptionFlow.filterNotNull()

    override fun requestStopRecording() {
        if (!recordingStateFlow.value && !recordingStartingFlow.value && externallyRecordedPath == null && !serviceEnded) return
        val requestedSession = sessionGeneration
        scope.launch {
            try {
                sessionMutex.withLock {
                    if (sessionGeneration != requestedSession) return@withLock
                    transcriptionStartJob?.cancel()
                    stopSessionLocked()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Error stopping recording from background request", e)
            }
        }
    }

    override fun release() {
        val pendingWrite = synchronized(transcriptPersistenceLock) { transcriptPersistenceJobs.remove(sessionTargetNoteId) }
        pendingWrite?.cancel()
        requestStopRecording()
    }

    internal companion object {
        val TRANSCRIPTION_HANDOFF_TIMEOUT: Duration = 1.5.seconds
        val DEFAULT_START_TIMEOUT: Duration = 10.seconds
    }
}
