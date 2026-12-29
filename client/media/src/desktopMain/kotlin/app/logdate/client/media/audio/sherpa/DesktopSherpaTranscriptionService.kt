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
    private val accumulatorLock = Any()
    private val accumulator = TranscriptAccumulator()

    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)
    private val terminalizer = TranscriptionSessionTerminalizer(_transcriptionFlow::emit)

    private var liveStream: OnlineStream? = null
    private var liveActive = false
    private val preRollRing = FloatArray(PRE_ROLL_SAMPLES)
    private var preRollWritePos = 0
    private var preRollCount = 0
    private var wasSpeechDetected = false
    private var totalSamples = 0L
    private var streamAcceptedSamples = 0L
    private var activeClauseId: Long? = null
    private var activeClauseStartSample = 0L
    private val pendingClauseIds = ArrayDeque<Long>()
    private var livePcmChannel: Channel<FloatArray>? = null
    private var liveDecoderJob: Job? = null
    private var refinementChannel: Channel<PendingSegment>? = null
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

    override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = _transcriptionFlow.asSharedFlow()

    override suspend fun warmUp() {
        modelManager.cleanupRetiredModels()
        vadProvider.ensureInitialized()
        onlineRecognizer.ensureInitialized()
        offlineRecognizer.ensureInitialized()
    }

    override fun checkOfflineModelAvailability() = modelDownload.checkAvailability()

    override fun startOfflineModelDownload() = modelDownload.startDownload()

    override val supportsLiveTranscription: Boolean = true

    override val supportsFileTranscription: Boolean = true

    override suspend fun startLiveTranscription(): TranscriptionStartResult {
        if (liveActive) return TranscriptionStartResult.AlreadyRunning
        modelManager.cleanupRetiredModels()
        val vadReady = vadProvider.ensureInitialized()
        if (!vadReady) {
            return TranscriptionStartResult.Failed(TranscriptionFailure.NotAvailable).also {
                _transcriptionFlow.emit(TranscriptionResult.Error(TranscriptionFailure.NotAvailable))
            }
        }
        val streamingReady = onlineRecognizer.ensureInitialized()
        if (!streamingReady) {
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

        val refineChan = Channel<PendingSegment>(capacity = 64)
        refinementChannel = refineChan
        refinementWorker =
            scope.launch(Dispatchers.Default) {
                for (item in refineChan) {
                    processRefinement(item)
                }
            }

        val pcmChan = Channel<FloatArray>(capacity = 128)
        livePcmChannel = pcmChan
        liveDecoderJob =
            scope.launch(Dispatchers.Default) {
                for (chunk in pcmChan) {
                    processLiveChunk(chunk)
                }
            }
        return TranscriptionStartResult.Started
    }

    /** Non-blocking entry point called from the desktop capture thread with 16 kHz mono floats. */
    fun acceptLivePcm(samples16kMono: FloatArray) {
        if (!liveActive || samples16kMono.isEmpty()) return
        livePcmChannel?.trySend(samples16kMono)
    }

    override suspend fun stopLiveTranscription(): TranscriptionResult {
        if (!liveActive) {
            return _transcriptionFlow.replayCache.lastOrNull() ?: TranscriptionResult.Cancelled
        }
        liveActive = false
        livePcmChannel?.close()
        liveDecoderJob?.join()
        livePcmChannel = null
        liveDecoderJob = null

        val stream = liveStream
        if (stream != null) {
            vadProvider.flush()
            drainVadSegments()
            stream.inputFinished()
            while (onlineRecognizer.isReady(stream)) {
                onlineRecognizer.decode(stream)
            }
            val finalDraft = onlineRecognizer.getResult(stream)
            if (finalDraft.text.isNotBlank()) {
                commitDraft(finalDraft.text, finalDraft.tokens.toList(), finalDraft.timestamps.toList())
            }
            stream.release()
            liveStream = null
        }

        refinementChannel?.close()
        val drained = withTimeoutOrNull(5_000L) { refinementWorker?.join() } != null
        if (!drained) {
            refinementWorker?.cancel()
        }
        refinementChannel = null
        refinementWorker = null
        inFlightRefinements.set(0)
        vadProvider.reset()

        val result =
            synchronized(accumulatorLock) {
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
        when (result) {
            is TranscriptionResult.Success -> terminalizer.complete(result)
            is TranscriptionResult.Error -> terminalizer.fail(result.reason)
            else -> terminalizer.cancel()
        }
        return result
    }

    private suspend fun processLiveChunk(samples: FloatArray) {
        val stream = liveStream ?: return
        val frameStart = totalSamples
        totalSamples += samples.size.toLong()
        vadProvider.acceptWaveform(samples)
        val speechDetected = vadProvider.isSpeechDetected()

        if (speechDetected) {
            if (!wasSpeechDetected) {
                val preRoll = drainPreRoll()
                activeClauseStartSample = (frameStart - preRoll.size).coerceAtLeast(0L)
                if (activeClauseId == null) {
                    activeClauseId = synchronized(accumulatorLock) { accumulator.nextClauseId() }
                }
                if (preRoll.isNotEmpty()) {
                    stream.acceptWaveform(preRoll, SAMPLE_RATE)
                    streamAcceptedSamples += preRoll.size
                }
            }
            stream.acceptWaveform(samples, SAMPLE_RATE)
            streamAcceptedSamples += samples.size
            while (onlineRecognizer.isReady(stream)) {
                onlineRecognizer.decode(stream)
            }
            val result = onlineRecognizer.getResult(stream)
            if (onlineRecognizer.isEndpoint(stream)) {
                if (result.text.isNotBlank()) {
                    val emission = commitDraft(result.text, result.tokens.toList(), result.timestamps.toList())
                    terminalizer.progress(emission)
                }
                onlineRecognizer.reset(stream)
                streamAcceptedSamples = 0L
            } else if (result.text.isNotBlank()) {
                val clauseId =
                    activeClauseId ?: synchronized(accumulatorLock) { accumulator.nextClauseId() }.also {
                        activeClauseId = it
                    }
                val startMs = samplesToMs(activeClauseStartSample)
                val emission =
                    synchronized(accumulatorLock) {
                        accumulator.updateStreamingTail(clauseId, result.text, startMs, System.currentTimeMillis())
                        buildProgress(inFlightRefinements.get() > 0)
                    }
                terminalizer.progress(emission)
            }
        } else {
            if (wasSpeechDetected) {
                injectSilenceTailAndEndpoint(stream)
            }
            appendPreRoll(samples)
        }
        wasSpeechDetected = speechDetected
        drainVadSegments()
    }

    private suspend fun injectSilenceTailAndEndpoint(stream: OnlineStream) {
        var remaining = SILENCE_TAIL_SAMPLES
        while (remaining > 0) {
            val len = remaining.coerceAtMost(SILENCE_CHUNK.size)
            val chunk = if (len == SILENCE_CHUNK.size) SILENCE_CHUNK else FloatArray(len)
            stream.acceptWaveform(chunk, SAMPLE_RATE)
            streamAcceptedSamples += len
            while (onlineRecognizer.isReady(stream)) {
                onlineRecognizer.decode(stream)
            }
            if (onlineRecognizer.isEndpoint(stream)) {
                val result = onlineRecognizer.getResult(stream)
                if (result.text.isNotBlank()) {
                    terminalizer.progress(commitDraft(result.text, result.tokens.toList(), result.timestamps.toList()))
                }
                onlineRecognizer.reset(stream)
                streamAcceptedSamples = 0L
                return
            }
            remaining -= len
        }
        val result = onlineRecognizer.getResult(stream)
        if (result.text.isNotBlank()) {
            terminalizer.progress(commitDraft(result.text, result.tokens.toList(), result.timestamps.toList()))
        }
        onlineRecognizer.reset(stream)
        streamAcceptedSamples = 0L
    }

    private fun commitDraft(
        text: String,
        tokens: List<String>,
        timestamps: List<Float>,
    ): TranscriptionResult.Success {
        val clauseId = activeClauseId ?: synchronized(accumulatorLock) { accumulator.nextClauseId() }
        val startMs = samplesToMs(activeClauseStartSample)
        val consumedMs = samplesToMs(streamAcceptedSamples)
        val utterance =
            TimedTranscriptBuilder.buildUtterance(text, startMs, consumedMs, tokens, timestamps)
        val willRefine = offlineRecognizer.isAvailable && refinementChannel != null
        pendingClauseIds.addLast(clauseId)
        activeClauseId = null
        streamAcceptedSamples = 0L
        return synchronized(accumulatorLock) {
            accumulator.commitDraftClause(clauseId, text, utterance, willRefine, System.currentTimeMillis())
            buildProgress(willRefine || inFlightRefinements.get() > 0)
        }
    }

    private fun drainVadSegments() {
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
                    ?: synchronized(accumulatorLock) { accumulator.nextClauseId() }
            val item =
                PendingSegment(
                    clauseId = clauseId,
                    startMs = samplesToMs(segment.start.toLong()),
                    durationMs = samplesToMs(samples.size.toLong()),
                    samples = samples,
                )
            if (channel.trySend(item).isSuccess) {
                inFlightRefinements.incrementAndGet()
            }
        }
    }

    private suspend fun processRefinement(item: PendingSegment) {
        try {
            val ready = offlineRecognizer.ensureInitialized()
            val result = if (ready) offlineRecognizer.transcribe(item.samples) else null
            val remaining = inFlightRefinements.decrementAndGet().coerceAtLeast(0)
            val emission =
                synchronized(accumulatorLock) {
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
                    buildProgress(remaining > 0)
                }
            terminalizer.progress(emission)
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
            try {
                if (!offlineRecognizer.ensureInitialized()) {
                    return@withLock TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
                }
                if (!vadProvider.ensureInitialized()) {
                    return@withLock TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
                }

                val samples = wavDecoder.decodeToMono16kHz(audioUri)
                if (samples == null || samples.isEmpty()) {
                    return@withLock TranscriptionResult.Error(TranscriptionFailure.AudioError)
                }

                val fileAccumulator = TranscriptAccumulator()
                try {
                    vadProvider.acceptWaveform(samples)
                    vadProvider.flush()

                    while (!vadProvider.isEmpty()) {
                        val segment = vadProvider.front()
                        vadProvider.pop()

                        val result = offlineRecognizer.transcribe(segment.samples) ?: continue
                        if (result.text.isBlank()) continue

                        val utterance =
                            TimedTranscriptBuilder.buildUtterance(
                                text = result.text,
                                utteranceStartMs = samplesToMs(segment.start.toLong()),
                                utteranceConsumedMs = samplesToMs(segment.samples.size.toLong()),
                                tokens = result.tokens.toList(),
                                timestampsSeconds = result.timestamps.toList(),
                            )
                        fileAccumulator.addSegment(result.text, utterance)
                        _transcriptionFlow.emit(
                            TranscriptionResult.Success(
                                text = fileAccumulator.build(),
                                timedTranscript = fileAccumulator.buildTimedTranscript(),
                                isFinal = false,
                                isRefining = true,
                                liveFrame = fileAccumulator.buildLiveFrame(),
                            ),
                        )
                    }
                } finally {
                    vadProvider.reset()
                }

                val finalResult =
                    TranscriptionResult.Success(
                        text = fileAccumulator.build(),
                        timedTranscript = fileAccumulator.buildTimedTranscript(),
                        isFinal = true,
                        isRefining = false,
                        liveFrame = fileAccumulator.buildLiveFrame(),
                    )
                _transcriptionFlow.emit(finalResult)
                finalResult
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Desktop file transcription failed", e)
                TranscriptionResult.Error(TranscriptionFailure.Unknown)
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

    private fun resetLiveState() {
        synchronized(accumulatorLock) { accumulator.reset() }
        preRollWritePos = 0
        preRollCount = 0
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

    private fun appendPreRoll(samples: FloatArray) {
        for (sample in samples) {
            preRollRing[preRollWritePos] = sample
            preRollWritePos = (preRollWritePos + 1) % PRE_ROLL_SAMPLES
            if (preRollCount < PRE_ROLL_SAMPLES) preRollCount++
        }
    }

    private fun drainPreRoll(): FloatArray {
        if (preRollCount == 0) return floatArrayOf()
        val out = FloatArray(preRollCount)
        val start = if (preRollCount < PRE_ROLL_SAMPLES) 0 else preRollWritePos
        for (i in 0 until preRollCount) {
            out[i] = preRollRing[(start + i) % PRE_ROLL_SAMPLES]
        }
        preRollWritePos = 0
        preRollCount = 0
        return out
    }

    private fun samplesToMs(sampleCount: Long): Long = ((sampleCount * 1000L) / SAMPLE_RATE).coerceAtLeast(0L)

    private data class PendingSegment(
        val clauseId: Long,
        val startMs: Long,
        val durationMs: Long,
        val samples: FloatArray,
    )

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val PRE_ROLL_SAMPLES = 4_000
        private const val SILENCE_TAIL_SAMPLES = 9_600
        private val SILENCE_CHUNK = FloatArray(512)
    }
}
