package app.logdate.feature.speech.recognition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.logdate.client.media.audio.HeardPitch
import app.logdate.client.media.audio.PitchTracker
import app.logdate.client.media.audio.download.ModelDownloadController
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.sherpa.internal.DualPassLiveCoordinator
import app.logdate.client.media.audio.transcription.FileTranscriptionProgress
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * On-device dual-pass transcription service using streaming Zipformer Kroko
 * for sub-200ms partials and rolling Parakeet TDT clause refinement.
 */
class SherpaOnnxTranscriptionService(
    private val context: Context,
    private val modelManager: SherpaOnnxModelManager,
    private val audioDecoder: AudioDecoder,
    private val recognizerProvider: SherpaOnnxRecognizerProvider,
    private val vadProvider: SherpaOnnxVadProvider,
    private val offlineRecognizerProvider: SherpaOnnxOfflineRecognizerProvider,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope,
    private val accumulator: TranscriptAccumulator,
) : TranscriptionService {
    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)
    private val terminalizer = TranscriptionSessionTerminalizer(_transcriptionFlow::emit)
    private val audioCapture = TranscriptionAudioCapture(context)
    private val transcriptProcessor =
        SherpaOnnxTranscriptProcessor(
            audioDecoder = audioDecoder,
            recognizerProvider = recognizerProvider,
            offlineRecognizerProvider = offlineRecognizerProvider,
            createFileVad = { SherpaOnnxVadProvider(modelManager, modelLoadDispatcher) },
            terminalizer = terminalizer,
        )
    private val liveDecoder =
        DualPassLiveCoordinator(
            streamBackend = SherpaOnnxStreamBackend(recognizerProvider),
            vadBackend = SherpaOnnxVadBackend(vadProvider),
            accumulator = accumulator,
            terminalizer = terminalizer,
            refiner = ParakeetRollingRefiner(offlineRecognizerProvider),
        )

    private var stream: SherpaOnnxStreamHandle? = null
    private val streamLock = ReentrantLock()

    override fun updatePreferredInputDevice(deviceId: String?): Boolean = audioCapture.updatePreferredInputDevice(deviceId)

    private var recognitionJob: Job? = null
    private var refinementJob: Job? = null

    @Volatile
    private var isListening = false

    @Volatile
    private var latestPitch: HeardPitch? = null

    override val currentPitch: HeardPitch?
        get() = latestPitch.takeIf { isListening }

    private val floatBuffer = FloatArray(BUFFER_SIZE_SHORTS)

    override suspend fun warmUp() {
        recognizerProvider.ensureInitialized()
        vadProvider.ensureInitialized()
    }

    override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = _transcriptionFlow.asSharedFlow()

    override suspend fun startLiveTranscription(): TranscriptionStartResult {
        if (isListening) return TranscriptionStartResult.AlreadyRunning

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Napier.e("RECORD_AUDIO permission not granted for transcription")
            _transcriptionFlow.emit(TranscriptionResult.Error(TranscriptionFailure.PermissionDenied))
            return TranscriptionStartResult.Failed(TranscriptionFailure.PermissionDenied)
        }

        refinementJob?.cancelAndJoin()
        refinementJob = null
        liveDecoder.cancelRefinementWorker()
        terminalizer.cancel()
        liveDecoder.clearRefinementBuffer()
        liveDecoder.resetTiming()

        var sessionAccepted = false
        return try {
            val ar = audioCapture.start(BUFFER_SIZE_BYTES)
            val acknowledgement = terminalizer.begin()
            if (acknowledgement != TranscriptionStartResult.Started) {
                audioCapture.stop()
                return acknowledgement
            }
            sessionAccepted = true
            isListening = true
            liveDecoder.startRefinementWorker(scope)

            scope.launch(Dispatchers.Default) {
                try {
                    offlineRecognizerProvider.ensureInitialized()
                } catch (e: Exception) {
                    Napier.w("Parakeet TDT pre-warm failed; rolling refinement will be unavailable", e)
                } catch (e: OutOfMemoryError) {
                    Napier.w("Parakeet TDT pre-warm ran out of memory; rolling refinement will be unavailable", e)
                } catch (e: LinkageError) {
                    Napier.w("Parakeet TDT pre-warm hit a linkage error; rolling refinement will be unavailable", e)
                }
            }

            val preBuffer = ArrayDeque<FloatArray>()
            recognitionJob =
                scope.launch(Dispatchers.IO) {
                    try {
                        val shortBuffer = ShortArray(BUFFER_SIZE_SHORTS)
                        latestPitch = null
                        val pitch = PitchTracker(SherpaOnnxRecognizerProvider.SAMPLE_RATE) { latestPitch = it }
                        var consecutiveEmptyReads = 0

                        suspend fun readSamples(): Int {
                            val count = ar.read(shortBuffer, 0, shortBuffer.size)
                            when {
                                count > 0 -> {
                                    consecutiveEmptyReads = 0
                                    for (index in 0 until count) pitch.add(shortBuffer[index] / 32768f)
                                }

                                count < 0 -> {
                                    throw AudioCaptureException("AudioRecord.read failed with code $count")
                                }

                                else -> {
                                    consecutiveEmptyReads += 1
                                    if (consecutiveEmptyReads >= MAX_CONSECUTIVE_EMPTY_READS) {
                                        throw AudioCaptureException("AudioRecord produced no samples")
                                    }
                                    delay(EMPTY_READ_RETRY_DELAY_MS)
                                }
                            }
                            return count
                        }

                        withTimeout(MODEL_INITIALIZATION_TIMEOUT_MS) {
                            supervisorScope {
                                val initialization =
                                    async {
                                        recognizerProvider.ensureInitialized()
                                        vadProvider.ensureInitialized()
                                    }

                                while (isActive && isListening && initialization.isActive) {
                                    val shortsRead = readSamples()
                                    if (shortsRead > 0) {
                                        preBuffer.addLast(shortsToFloats(shortBuffer, shortsRead))
                                    }
                                }
                                initialization.await()
                            }
                        }

                        currentCoroutineContext().ensureActive()

                        val s = SherpaOnnxStreamHandle(recognizerProvider.createStream())
                        stream = s

                        for (samples in preBuffer) {
                            liveDecoder.processSamples(s, samples)
                        }
                        preBuffer.clear()

                        while (isActive && isListening) {
                            val shortsRead = readSamples()
                            if (shortsRead <= 0) continue

                            liveDecoder.processSamples(s, shortsToFloats(shortBuffer, shortsRead))
                        }
                    } catch (e: TimeoutCancellationException) {
                        isListening = false
                        audioCapture.stop()
                        Napier.e("Live transcription model initialization timed out", e)
                        liveDecoder.cancelRefinementWorker()
                        terminalizer.fail(TranscriptionFailure.NotAvailable)
                        vadProvider.reset()
                        releaseStream()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OutOfMemoryError) {
                        isListening = false
                        audioCapture.stop()
                        Napier.e("Live transcription ran out of memory after start", e)
                        liveDecoder.cancelRefinementWorker()
                        terminalizer.fail(TranscriptionFailure.NotAvailable)
                        vadProvider.reset()
                        releaseStream()
                    } catch (e: LinkageError) {
                        isListening = false
                        audioCapture.stop()
                        Napier.e("Live transcription hit a linkage error after start", e)
                        liveDecoder.cancelRefinementWorker()
                        terminalizer.fail(TranscriptionFailure.NotAvailable)
                        vadProvider.reset()
                        releaseStream()
                    } catch (e: Exception) {
                        if (!isListening && e is AudioCaptureException) return@launch
                        isListening = false
                        audioCapture.stop()
                        val reason =
                            if (e is AudioCaptureException) {
                                TranscriptionFailure.AudioError
                            } else {
                                TranscriptionFailure.NotAvailable
                            }
                        Napier.e("Live transcription failed after start", e)
                        liveDecoder.cancelRefinementWorker()
                        terminalizer.fail(reason)
                        vadProvider.reset()
                        releaseStream()
                    }
                }

            Napier.d("Sherpa-ONNX dual-pass recognition started (${SherpaOnnxRecognizerProvider.SAMPLE_RATE}Hz, mono)")
            TranscriptionStartResult.Started
        } catch (e: Exception) {
            isListening = false
            audioCapture.stop()
            liveDecoder.cancelRefinementWorker()
            Napier.e("Failed to start Sherpa-ONNX transcription", e)
            val reason = TranscriptionFailure.AudioError
            if (sessionAccepted) {
                terminalizer.fail(reason)
            } else {
                _transcriptionFlow.emit(TranscriptionResult.Error(reason))
            }
            TranscriptionStartResult.Failed(reason)
        }
    }

    override suspend fun stopLiveTranscription(): TranscriptionResult {
        if (!isListening) {
            return _transcriptionFlow.replayCache.lastOrNull() ?: TranscriptionResult.Cancelled
        }
        isListening = false
        audioCapture.stop()

        recognitionJob?.join()
        recognitionJob = null

        try {
            val s = stream
            if (s != null) {
                liveDecoder.flushOnStop(s)
            }
        } catch (e: Exception) {
            Napier.e("Error flushing dual-pass decoder on stop", e)
            liveDecoder.cancelRefinementWorker()
            terminalizer.fail(TranscriptionFailure.AudioError)
            vadProvider.reset()
            releaseStream()
            return TranscriptionResult.Error(TranscriptionFailure.AudioError)
        }

        val drained = withTimeoutOrNull(STOP_REFINEMENT_DRAIN_TIMEOUT_MS) { liveDecoder.drainRefinementWorker() } != null
        if (!drained) {
            Napier.w("Timed out draining trailing rolling refinement; settling with streaming text")
            liveDecoder.cancelRefinementWorker()
        }
        accumulator.settleAllPending()

        val canFallbackRefine = liveDecoder.hasRefinementUtterances && offlineRecognizerProvider.isAvailable
        val streamingText = accumulator.build()
        val result =
            TranscriptionResult.Success(
                text = streamingText,
                timedTranscript = accumulator.buildTimedTranscript(),
                isFinal = true,
                isRefining = canFallbackRefine,
                liveFrame = accumulator.buildLiveFrame(),
            )
        val stopResult =
            if (streamingText.isBlank()) {
                TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected)
            } else {
                result
            }
        if (streamingText.isBlank()) {
            terminalizer.fail(TranscriptionFailure.NoSpeechDetected)
        } else if (canFallbackRefine) {
            terminalizer.progress(result)
        } else {
            terminalizer.complete(result)
        }

        liveDecoder.advanceStreamTiming()
        vadProvider.reset()
        releaseStream()

        if (canFallbackRefine && streamingText.isNotBlank()) {
            val utterances = liveDecoder.takeRefinementUtterances()
            refinementJob =
                scope.launch(Dispatchers.Default) {
                    transcriptProcessor.refine(
                        utterances = utterances,
                        streamingFallback = result.copy(isRefining = false),
                    )
                }
        }
        return stopResult
    }

    override suspend fun transcribeAudioFile(audioUri: String): TranscriptionResult = transcriptProcessor.transcribeAudioFile(audioUri)

    override suspend fun transcribeAudioFile(
        audioUri: String,
        progress: FileTranscriptionProgress,
    ): TranscriptionResult = transcriptProcessor.transcribeAudioFile(audioUri, progress)

    override suspend fun cancelTranscription() {
        isListening = false
        audioCapture.stop()
        recognitionJob?.cancelAndJoin()
        recognitionJob = null
        refinementJob?.cancelAndJoin()
        refinementJob = null
        liveDecoder.cancelRefinementWorker()
        liveDecoder.clearRefinementBuffer()
        vadProvider.reset()
        releaseStream()
        terminalizer.cancel()
    }

    override fun getSupportedLanguages(): List<String> =
        if (modelManager.isMultilingualRefinementTier && modelManager.isRefinementModelReady()) {
            modelManager.refinementModelSpec().languages.ifEmpty { listOf("en-US") }
        } else {
            listOf("en-US")
        }

    override fun setLanguage(languageCode: String) {
        Napier.d("Sherpa-ONNX language set request: $languageCode")
    }

    override val supportsLiveTranscription: Boolean = true

    override val supportsFileTranscription: Boolean = true

    private val modelDownload =
        ModelDownloadController(
            request = modelManager.refinementDownloadRequest(),
            scope = scope,
            isReady = { modelManager.checkRefinementModelReady() },
            download = { modelManager.downloadRefinementModel() },
        )

    override val offlineModelDownloadStatus: StateFlow<ModelDownloadStatus> = modelDownload.status

    override fun checkOfflineModelAvailability() = modelDownload.checkAvailability()

    override fun startOfflineModelDownload() = modelDownload.startDownload()

    override suspend fun resetTranscription() {
        accumulator.reset()
        liveDecoder.resetTiming()

        if (isListening) {
            stopLiveTranscription()
            startLiveTranscription()
        }
    }

    override fun release() {
        isListening = false
        cancelJobs()
        liveDecoder.cancelRefinementWorker()
        liveDecoder.clearRefinementBuffer()
        audioCapture.stop()
        releaseStream()
        vadProvider.release()
        offlineRecognizerProvider.release()
        recognizerProvider.release()
        accumulator.reset()
        liveDecoder.resetTiming()
    }

    private fun cancelJobs() {
        recognitionJob?.cancel()
        recognitionJob = null
        refinementJob?.cancel()
        refinementJob = null
    }

    private fun shortsToFloats(
        shorts: ShortArray,
        count: Int,
    ): FloatArray {
        for (i in 0 until count) floatBuffer[i] = shorts[i] / 32768.0f
        return floatBuffer.copyOf(count)
    }

    private fun releaseStream() {
        streamLock.withLock {
            val active = stream
            stream = null
            try {
                active?.release()
            } catch (e: Exception) {
                Napier.e("Error releasing Sherpa-ONNX stream", e)
            }
        }
    }

    companion object {
        private const val BUFFER_SIZE_SHORTS = 512
        private const val BUFFER_SIZE_BYTES = BUFFER_SIZE_SHORTS * 2
        private const val MAX_CONSECUTIVE_EMPTY_READS = 50
        private const val EMPTY_READ_RETRY_DELAY_MS = 10L
        private const val MODEL_INITIALIZATION_TIMEOUT_MS = 30_000L
        private const val STOP_REFINEMENT_DRAIN_TIMEOUT_MS = 5_000L
    }
}
