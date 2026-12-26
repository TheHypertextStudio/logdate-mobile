package app.logdate.client.media.audio

import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * Interface for audio recording functionality across platforms
 */
interface AudioRecordingManager {
    /** Durable editor destination for this session; reading it never starts capture. */
    val currentRecordingDraftId: Uuid? get() = null

    /**
     * Starts audio recording.
     *
     * @param targetNoteId The UUID that the eventual saved audio note will use.
     *   When supplied, the recording manager persists refined transcription
     *   results to [app.logdate.client.repository.transcription.TranscriptionRepository]
     *   under this id, so the polished transcript survives the editor view
     *   model lifecycle, process death, and any later viewer that loads the
     *   note. If null, refinement is in-memory only and is lost when the
     *   recording session ends.
     * @return True if recording started successfully
     */
    suspend fun startRecording(targetNoteId: Uuid? = null): Boolean

    /**
     * Starts recording only after [onTargetReady] has durably associated the allocated path
     * with its owning draft. Implementations that can allocate a target before capture should
     * override this overload; the default preserves compatibility for non-recoverable platforms.
     */
    suspend fun startRecording(
        targetNoteId: Uuid?,
        onTargetReady: suspend (String) -> Boolean,
    ): Boolean

    /**
     * Stops audio recording
     * @return URI to the recorded audio file, or null if recording failed
     */
    suspend fun stopRecording(): String?

    /**
     * Stops audio recording and returns the finalized file without waiting for live transcription
     * handoff. Used when restarting a take whose transcript is immediately discarded while the
     * audio file is still kept as a fallback.
     */
    suspend fun stopRecordingDiscardingTranscript(): String? = stopRecording()

    /**
     * Gets a flow of audio level values during recording (0.0 to 1.0)
     */
    fun getAudioLevelFlow(): Flow<Float>

    /**
     * How high the sound is right now, as [PitchTracker] hears it. It is null when it is quiet, and
     * where nothing listens to the raw audio, such as without live transcription.
     */
    val currentPitch: HeardPitch?
        get() = null

    /**
     * Gets a flow of time elapsed during recording
     */
    fun getRecordingDurationFlow(): Flow<Duration>

    /**
     * Gets a flow of transcription text if available
     */
    fun getTranscriptionFlow(): Flow<String?>

    /**
     * Gets structured transcription updates when timing metadata is available.
     */
    fun getStructuredTranscriptionFlow(): Flow<TranscriptionResult> = emptyFlow()

    /**
     * Emits whether a recording session is active.
     *
     * A session can end outside the editor: a notification action, the platform reclaiming
     * the microphone, or the recorder failing mid-session. Emitting `false` lets the UI that
     * started the session finalize it (collect the file through [stopRecording]) instead of
     * showing a live recording that no longer exists. The default never emits, which keeps
     * the UI's own start/stop calls as the only source of truth on platforms without
     * out-of-band stops.
     */
    fun getRecordingStateFlow(): Flow<Boolean> = emptyFlow()

    /**
     * Sets the transcription service to use for speech recognition
     */
    fun setTranscriptionService(service: TranscriptionService)

    /**
     * Resets accumulated transcription text. Used when restarting a recording.
     * Default implementation is a no-op.
     */
    suspend fun resetTranscription() {}

    /**
     * Releases resources when recording is no longer needed
     */
    fun release()

    /**
     * Fire-and-forget request to stop any in-progress recording. Useful from
     * lifecycle hooks (e.g. ViewModel.onCleared) where there is no live
     * coroutine scope to await a suspending [stopRecording] call.
     *
     * Implementations should perform the stop on their own internal scope so
     * the foreground service is released cleanly without dragging an in-flight
     * Whisper refinement pass down with it. Default is a no-op.
     */
    fun requestStopRecording() {}

    /**
     * Pauses the current recording if supported by the platform.
     * Default implementation does nothing and returns false.
     *
     * @return True if recording was successfully paused.
     */
    suspend fun pauseRecording(): Boolean = false

    /**
     * Resumes a paused recording if supported by the platform.
     * Default implementation does nothing and returns false.
     *
     * @return True if recording was successfully resumed.
     */
    suspend fun resumeRecording(): Boolean = false

    /**
     * Seconds until the recording stops by itself because it is quiet, or null while it is not about to.
     * Platforms that never stop a quiet recording never emit.
     */
    fun getQuietStopCountdownFlow(): Flow<Int?> = emptyFlow()

    /**
     * Records on through the quiet, however long it lasts, until someone stops this recording.
     * The next recording stops in the quiet again.
     *
     * @return True if the recording goes on.
     */
    fun keepRecordingInQuiet(): Boolean = false

    /** Whether this active session can safely continue after its editor is disposed. */
    val continuesWithoutEditor: Boolean
        get() = false

    /** Whether recording is currently in progress. */
    val isRecording: Boolean

    /** Whether the platform is still confirming a requested recording start. */
    val isStartingRecording: Boolean
        get() = false

    fun getRecordingStartingFlow(): Flow<Boolean> = emptyFlow()

    /** Identity of the block owning the current session, when the platform exposes it. */
    val currentRecordingTargetNoteId: Uuid?
        get() = null

    val currentRecordingPaused: Boolean
        get() = false

    fun getRecordingPausedFlow(): Flow<Boolean> = emptyFlow()

    /**
     * Filesystem path of an active or completed recording awaiting handoff, or null.
     *
     * Surfaced so the editor can write the path into the entry draft's pending-media list
     * while a recording is in flight — that's the recovery anchor used to validate or
     * delete the file if the process dies before the recording finalizes.
     *
     * Default null so platforms that don't surface a path (or that don't support recording)
     * fall through gracefully; orphan recovery on those platforms degrades to "Failed".
     */
    val currentRecordingPath: String?
        get() = null
}
