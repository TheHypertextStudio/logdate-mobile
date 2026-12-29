package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.download.ModelDownloadController
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.transcription.TimedTranscriptBuilder
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
import com.k2fsa.sherpa.onnx.OnlineStream
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * Desktop dual-pass transcription service backed by Sherpa-ONNX JVM:
 * - Loop 1 feeds live 16 kHz mono PCM from [DesktopAudioRecordingManager] into
 *   streaming Zipformer Kroko gated by `SileroVad.isSpeechDetected()`.
 * - Loop 2 refines each completed `Vad.front()` clause in place using Parakeet
 *   TDT v3 on a background worker while the speaker continues talking.
 */
internal class DesktopSherpaTranscriptionService(
    private val modelManager: DesktopSherpaModelManager = DesktopSherpaModelManager(),
    private val vadProvider: DesktopSherpaVadProvider = DesktopSherpaVadProvider(modelManager),
    private val onlineRecognizer: DesktopSherpaOnlineRecognizerProvider =
        DesktopSherpaOnlineRecognizerProvider(modelManager),
    private val offlineRecognizer: DesktopSherpaOfflineRecognizerProvider =
        DesktopSherpaOfflineRecognizerProvider(modelManager),
    private val wavDecoder: DesktopWavDecoder = DesktopWavDecoder(),
) : TranscriptionService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fileTranscriptionMutex = Mutex()

    // Serializes accumulator mutations and progress emissions so a slower streaming
    // draft snapshot cannot overwrite a newer refined clause from the worker loop.
    private val accumulatorMutex = Mutex()
    private val accumulator = TranscriptAccumulator()
    private val preRollBuffer = DesktopPreRollBuffer()

    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)
    private val terminalizer = TranscriptionSessionTerminalizer(_transcriptionFlow::emit)

    private var liveStream: OnlineStream? = null
    private var liveActive = false
    private var wasSpeechDetected = false
    private var totalSamples = 0L
    private var streamAcceptedSamples = 0L
    private var activeClauseId: Long? = null
    private var activeClauseStartSample = 0L
    private val pendingClauseIds = ArrayDeque<Long>()
    private var livePcmChannel: Channel<FloatArray>? = null
    private var liveDecoderJob: Job? = null
    private var refinementChannel: Channel<PendingDesktopSegment>? = null
    private var refinementWorker: Job? = null
    private val inFlightRefinements = AtomicInteger(0)

    private val modelDownload =
        ModelDownloadController(
            request = modelManager.refinementDownloadRequest(),
            scope = scope,
            isReady = { modelManager.checkRefinementModelReady() },
            download = { modelManager.downloadRefinementModel() },
        )

    override val offlineModelDownloadStatus: StateFlow<ModelDownloadStatus> = modelDownload.status
    override val supportsLiveTranscription: Boolean = true
    override val supportsFileTranscription: Boolean = true

    override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = _transcriptionFlow.asSharedFlow()

    override suspend fun warmUp() {
        modelManager.cleanupRetiredModels()
        vadProvider.ensureInitialized()
        onlineRecognizer.ensureInitialized()
        offlineRecognizer.ensureInitialized()
    }

    override fun checkOfflineModelAvailability() = modelDownload.checkAvailability()

    override fun startOfflineModelDownload() = modelDownload.startDownload()

    override suspend fun startLiveTranscription(): TranscriptionStartResult {
        if (liveActive) return TranscriptionStartResult.AlreadyRunning
        modelManager.cleanupRetiredModels()
        if (!vadProvider.ensureInitialized() || !onlineRecognizer.ensureInitialized()) {
            return TranscriptionStartResult.Failed(TranscriptionFailure.NotAvailable).also {
                _transcriptionFlow.emit(TranscriptionResult.Error(TranscriptionFailure.NotAvailable))
            }
        }
        // Parakeet refinement runs in parallel when installed; live drafts still work without it.
        scope.launch { offlineRecognizer.ensureInitialized() }

        resetLiveState()
        val acknowledgement = terminalizer.begin()
        if (acknowledgement != TranscriptionStartResult.Started) return acknowledgement

        liveStream = onlineRecognizer.createStream()
        liveActive = true

        val refineChan = Channel<PendingDesktopSegment>(capacity = DESKTOP_REFINEMENT_CHANNEL_CAPACITY)
        refinementChannel = refineChan
        refinementWorker = scope.launch(Dispatchers.Default) { for (item in refineChan) processRefinement(item) }

        val pcmChan = Channel<FloatArray>(capacity = DESKTOP_PCM_CHANNEL_CAPACITY)
        livePcmChannel = pcmChan
        liveDecoderJob = scope.launch(Dispatchers.Default) { for (chunk in pcmChan) processLiveChunk(chunk) }
        return TranscriptionStartResult.Started
    }

    /** Non-blocking entry point called from the desktop capture thread with 16 kHz mono floats. */
    fun acceptLivePcm(samples16kMono: FloatArray) {
        if (!liveActive || samples16kMono.isEmpty()) return
        livePcmChannel?.trySend(samples16kMono)
    }

    override suspend fun stopLiveTranscription(): TranscriptionResult {
        if (!liveActive) return _transcriptionFlow.replayCache.lastOrNull() ?: TranscriptionResult.Cancelled
        liveActive = false
        livePcmChannel?.close()
        liveDecoderJob?.join()
        livePcmChannel = null
        liveDecoderJob = null
        flushActiveLiveStream()
        refinementChannel?.close()
        val drained = withTimeoutOrNull(DESKTOP_REFINEMENT_DRAIN_TIMEOUT_MS) { refinementWorker?.join() } != null
        if (!drained) refinementWorker?.cancel()
        refinementChannel = null
        refinementWorker = null
        inFlightRefinements.set(0)
        vadProvider.reset()

        val result = buildFinalLiveResult()
        when (result) {
            is TranscriptionResult.Success -> terminalizer.complete(result)
            is TranscriptionResult.Error -> terminalizer.fail(result.reason)
            else -> terminalizer.cancel()
        }
        return result
    }

    private suspend fun flushActiveLiveStream() {
        val stream = liveStream ?: return
        vadProvider.flush()
        drainVadSegments()
        stream.inputFinished()
        while (onlineRecognizer.isReady(stream)) onlineRecognizer.decode(stream)
        val finalDraft = onlineRecognizer.getResult(stream)
        if (finalDraft.text.isNotBlank()) {
            commitDraft(finalDraft.text, finalDraft.tokens.toList(), finalDraft.timestamps.toList())
        }
        stream.release()
        liveStream = null
    }

    private suspend fun buildFinalLiveResult(): TranscriptionResult =
        accumulatorMutex.withLock {
            accumulator.settleAllPending()
            val text = accumulator.build()
            if (text.isBlank()) {
                TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected)
            } else {
                TranscriptionResult.Success(
                    text = text,
                    timedTranscript = accumulator.buildTimedTranscript(),
                    isFinal = true,
                    isRefining = false,
                    liveFrame = accumulator.buildLiveFrame(),
                )
            }
        }

    private suspend fun processLiveChunk(samples: FloatArray) {
        val stream = liveStream ?: return
        val frameStart = totalSamples
        totalSamples += samples.size.toLong()
        vadProvider.acceptWaveform(samples)
        val speechDetected = vadProvider.isSpeechDetected()
        if (speechDetected) {
            handleSpeechChunk(stream, samples, frameStart)
        } else {
            if (wasSpeechDetected) injectSilenceTailAndEndpoint(stream)
            preRollBuffer.append(samples)
        }
        wasSpeechDetected = speechDetected
        drainVadSegments()
    }

    private suspend fun handleSpeechChunk(
        stream: OnlineStream,
        samples: FloatArray,
        frameStart: Long,
    ) {
        if (!wasSpeechDetected) {
            val preRoll = preRollBuffer.drain()
            activeClauseStartSample = (frameStart - preRoll.size).coerceAtLeast(0L)
            if (activeClauseId == null) activeClauseId = accumulatorMutex.withLock { accumulator.nextClauseId() }
            if (preRoll.isNotEmpty()) {
                stream.acceptWaveform(preRoll, SAMPLE_RATE)
                streamAcceptedSamples += preRoll.size
            }
        }
        stream.acceptWaveform(samples, SAMPLE_RATE)
        streamAcceptedSamples += samples.size
        while (onlineRecognizer.isReady(stream)) onlineRecognizer.decode(stream)
        val result = onlineRecognizer.getResult(stream)
        if (onlineRecognizer.isEndpoint(stream)) {
            if (result.text.isNotBlank()) {
                commitDraft(result.text, result.tokens.toList(), result.timestamps.toList(), emit = true)
            }
            onlineRecognizer.reset(stream)
            streamAcceptedSamples = 0L
        } else if (result.text.isNotBlank()) {
            val clauseId =
                activeClauseId ?: accumulatorMutex.withLock { accumulator.nextClauseId() }.also { activeClauseId = it }
            val startMs = desktopSamplesToMs(activeClauseStartSample)
            accumulatorMutex.withLock {
                accumulator.updateStreamingTail(clauseId, result.text, startMs, System.currentTimeMillis())
                terminalizer.progress(buildProgress(inFlightRefinements.get() > 0))
            }
        }
    }

    private suspend fun injectSilenceTailAndEndpoint(stream: OnlineStream) {
        var remaining = DESKTOP_SILENCE_TAIL_SAMPLES
        while (remaining > 0) {
            val length = remaining.coerceAtMost(DESKTOP_SILENCE_CHUNK.size)
            val chunk = if (length == DESKTOP_SILENCE_CHUNK.size) DESKTOP_SILENCE_CHUNK else FloatArray(length)
            stream.acceptWaveform(chunk, SAMPLE_RATE)
            streamAcceptedSamples += length
            while (onlineRecognizer.isReady(stream)) onlineRecognizer.decode(stream)
            if (onlineRecognizer.isEndpoint(stream)) {
                finishEndpointedStream(stream)
                return
            }
            remaining -= length
        }
        finishEndpointedStream(stream)
    }

    private suspend fun finishEndpointedStream(stream: OnlineStream) {
        val result = onlineRecognizer.getResult(stream)
        if (result.text.isNotBlank()) {
            commitDraft(result.text, result.tokens.toList(), result.timestamps.toList(), emit = true)
        }
        onlineRecognizer.reset(stream)
        streamAcceptedSamples = 0L
    }

    private suspend fun commitDraft(
        text: String,
        tokens: List<String>,
        timestamps: List<Float>,
        emit: Boolean = false,
    ): TranscriptionResult.Success {
        val clauseId = activeClauseId ?: accumulatorMutex.withLock { accumulator.nextClauseId() }
        val utterance =
            TimedTranscriptBuilder.buildUtterance(
                text,
                desktopSamplesToMs(activeClauseStartSample),
                desktopSamplesToMs(streamAcceptedSamples),
                tokens,
                timestamps,
            )
        val willRefine = offlineRecognizer.isAvailable && refinementChannel != null
        pendingClauseIds.addLast(clauseId)
        activeClauseId = null
        streamAcceptedSamples = 0L
        return accumulatorMutex.withLock {
            accumulator.commitDraftClause(clauseId, text, utterance, willRefine, System.currentTimeMillis())
            buildProgress(willRefine || inFlightRefinements.get() > 0).also { emission ->
                if (emit) terminalizer.progress(emission)
            }
        }
    }

    private suspend fun drainVadSegments() {
        while (!vadProvider.isEmpty()) {
            val segment = vadProvider.front()
            vadProvider.pop()
            val samples = segment.samples.copyOf()
            if (samples.isEmpty()) continue
            val channel = refinementChannel ?: continue
            if (!offlineRecognizer.isAvailable) continue
            val clauseId =
                pendingClauseIds.removeFirstOrNull()
                    ?: activeClauseId
                    ?: accumulatorMutex.withLock { accumulator.nextClauseId() }
            val item =
                PendingDesktopSegment(
                    clauseId = clauseId,
                    startMs = desktopSamplesToMs(segment.start.toLong()),
                    durationMs = desktopSamplesToMs(samples.size.toLong()),
                    samples = samples,
                )
            if (channel.trySend(item).isSuccess) inFlightRefinements.incrementAndGet()
        }
    }

    private suspend fun processRefinement(item: PendingDesktopSegment) {
        try {
            val result = if (offlineRecognizer.ensureInitialized()) offlineRecognizer.transcribe(item.samples) else null
            val remaining = inFlightRefinements.decrementAndGet().coerceAtLeast(0)
            accumulatorMutex.withLock {
                if (result != null && result.text.isNotBlank()) {
                    val utterance =
                        TimedTranscriptBuilder.buildUtterance(
                            text = result.text,
                            utteranceStartMs = item.startMs,
                            utteranceConsumedMs = item.durationMs,
                            tokens = result.tokens.toList(),
                            timestampsSeconds = result.timestamps.toList(),
                        )
                    accumulator.replaceWithRefinedClause(item.clauseId, result.text, utterance, System.currentTimeMillis())
                } else if (remaining == 0) {
                    accumulator.settleAllPending()
                }
                terminalizer.progress(buildProgress(remaining > 0))
            }
        } catch (e: CancellationException) {
            inFlightRefinements.decrementAndGet()
            throw e
        } catch (e: Exception) {
            Napier.w("Desktop rolling clause refinement failed", e)
            inFlightRefinements.decrementAndGet()
        }
    }

    override suspend fun transcribeAudioFile(audioUri: String): TranscriptionResult =
        fileTranscriptionMutex.withLock {
            transcribeDesktopAudioFile(audioUri, offlineRecognizer, vadProvider, wavDecoder) { result ->
                _transcriptionFlow.emit(result)
            }
        }

    override suspend fun cancelTranscription() {
        liveActive = false
        livePcmChannel?.close()
        liveDecoderJob?.cancel()
        livePcmChannel = null
        liveDecoderJob = null
        refinementChannel?.close()
        refinementWorker?.cancel()
        refinementChannel = null
        refinementWorker = null
        inFlightRefinements.set(0)
        liveStream?.release()
        liveStream = null
        vadProvider.reset()
        terminalizer.cancel()
    }

    override fun getSupportedLanguages(): List<String> =
        if (modelManager.isRefinementModelReady()) {
            DesktopSherpaModelManager.PARAKEET_V3_SUPPORTED_LANGUAGES
        } else {
            listOf("en-US")
        }

    override fun setLanguage(languageCode: String) {
        Napier.d("Desktop Sherpa transcription language set request: $languageCode")
    }

    override suspend fun resetTranscription() {
        resetLiveState()
    }

    override fun release() {
        liveActive = false
        livePcmChannel?.close()
        refinementChannel?.close()
        liveStream?.release()
        liveStream = null
        scope.cancel()
        onlineRecognizer.release()
        offlineRecognizer.release()
        vadProvider.release()
    }

    private suspend fun resetLiveState() {
        accumulatorMutex.withLock { accumulator.reset() }
        preRollBuffer.clear()
        wasSpeechDetected = false
        totalSamples = 0L
        streamAcceptedSamples = 0L
        activeClauseId = null
        activeClauseStartSample = 0L
        pendingClauseIds.clear()
        inFlightRefinements.set(0)
    }

    private fun buildProgress(isRefining: Boolean): TranscriptionResult.Success =
        TranscriptionResult.Success(
            text = accumulator.build(),
            timedTranscript = accumulator.buildTimedTranscript(),
            isFinal = false,
            isRefining = isRefining,
            liveFrame = accumulator.buildLiveFrame(),
        )

    companion object {
        const val SAMPLE_RATE = DESKTOP_SAMPLE_RATE
    }
}
