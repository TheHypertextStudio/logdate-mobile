package app.logdate.feature.editor.ui.editor

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal interface AudioCaptureStartGate {
    fun claim(blockId: Uuid): Uuid?

    fun release(
        blockId: Uuid,
        token: Uuid,
    )

    /** Remembers the start that holds [token], so Back can cancel it instead of being ignored. */
    fun track(
        token: Uuid,
        job: Job,
    ) = Unit
}

/** Start jobs that hold a reservation. The view model owns one so it outlives recompositions. */
internal class PendingAudioCaptureStarts {
    private val jobs = MutableStateFlow<Map<Uuid, Job>>(emptyMap())
    private val backPending = MutableStateFlow(false)

    fun track(
        token: Uuid,
        job: Job,
    ) {
        jobs.update { it + (token to job) }
        job.invokeOnCompletion { jobs.update { current -> current - token } }
    }

    fun active(): List<Job> = jobs.value.values.toList()

    fun beginBack(): Boolean = backPending.compareAndSet(expect = false, update = true)

    fun endBack() {
        backPending.value = false
    }
}

/** Standalone content may render controls, but only an editor owner can authorize capture. */
internal val LocalAudioCaptureStartGate = staticCompositionLocalOf<AudioCaptureStartGate?> { null }

internal class EditorAudioCaptureStartGate(
    private val state: MutableStateFlow<EditorState>,
    private val inputTokens: Map<Uuid, Uuid>? = null,
    private val starts: PendingAudioCaptureStarts = PendingAudioCaptureStarts(),
    private val observed: () -> EditorState = { state.value },
) : AudioCaptureStartGate {
    constructor(viewModel: EntryEditorViewModel, inputTokens: Map<Uuid, Uuid>? = null) : this(
        viewModel.mutableEditorState,
        inputTokens,
        viewModel.pendingAudioCaptureStarts,
        { viewModel.editorState.value },
    )

    fun runWhenIdle(action: () -> Unit) {
        if (state.value.audioCaptureStartReservations.isEmpty()) action()
    }

    /**
     * Runs [action] now when no recording is starting. Otherwise cancels the starts and runs
     * it once they have settled, so Back is never silently dropped while the recorder spins
     * up. Repeated calls while the starts wind down run [action] once.
     */
    fun runCancellingStarts(
        scope: CoroutineScope,
        action: () -> Unit,
    ) {
        if (state.value.audioCaptureStartReservations.isEmpty()) return action()
        val pending = starts.active()
        if (pending.isEmpty() || !starts.beginBack()) return
        pending.forEach { it.cancel() }
        scope.launch {
            try {
                pending.joinAll()
            } finally {
                starts.endBack()
            }
            runWhenIdle(action)
        }
    }

    override fun track(
        token: Uuid,
        job: Job,
    ) = starts.track(token, job)

    override fun claim(blockId: Uuid): Uuid? = state.claimAudioCaptureStart(blockId, observed, inputTokens)

    override fun release(
        blockId: Uuid,
        token: Uuid,
    ) = state.releaseAudioCaptureStart(blockId, token)
}

internal fun EntryEditorViewModel.claimAudioCaptureStart(blockId: Uuid): Uuid? =
    mutableEditorState.claimAudioCaptureStart(blockId, observed = { editorState.value })

internal fun EntryEditorViewModel.releaseAudioCaptureStart(
    blockId: Uuid,
    token: Uuid,
) = mutableEditorState.releaseAudioCaptureStart(blockId, token)

private fun MutableStateFlow<EditorState>.claimAudioCaptureStart(
    blockId: Uuid,
    observed: () -> EditorState,
    inputTokens: Map<Uuid, Uuid>? = null,
): Uuid? {
    val token = Uuid.random()
    while (true) {
        val visible = observed()
        if (visible.isLoading || visible.isReadOnly(blockId)) return null
        val current = value
        if (inputTokens != null && inputTokens[blockId] != current.creationInputTokens[blockId]) return null
        if (current.isLoading ||
            current.isSaving ||
            current.isEditingLocked ||
            current.shouldExit ||
            current.isReadOnly(blockId) ||
            current.isRecordingAudio ||
            current.audioCaptureStartReservations.isNotEmpty()
        ) {
            return null
        }
        val block = current.blocks.firstOrNull { it.id == blockId } as? AudioBlockUiState ?: return null
        if (block.captureState != AudioCaptureState.Empty) return null
        val reserved =
            current.copy(
                audioCaptureStartReservations = current.audioCaptureStartReservations + (blockId to token),
                pendingDraftReveal = null,
            )
        if (compareAndSet(current, reserved)) {
            return token
        }
    }
}

private fun MutableStateFlow<EditorState>.releaseAudioCaptureStart(
    blockId: Uuid,
    token: Uuid,
) {
    while (true) {
        val current = value
        if (current.audioCaptureStartReservations[blockId] != token) return
        if (compareAndSet(
                current,
                current.copy(audioCaptureStartReservations = current.audioCaptureStartReservations - blockId),
            )
        ) {
            return
        }
    }
}

internal fun startReservedAudioCapture(
    gate: AudioCaptureStartGate?,
    blockId: Uuid,
    start: () -> Job,
): Job? {
    val token = gate?.claim(blockId) ?: return null
    return try {
        start().also { job ->
            job.invokeOnCompletion { gate.release(blockId, token) }
            gate.track(token, job)
        }
    } catch (failure: Throwable) {
        gate.release(blockId, token)
        throw failure
    }
}
