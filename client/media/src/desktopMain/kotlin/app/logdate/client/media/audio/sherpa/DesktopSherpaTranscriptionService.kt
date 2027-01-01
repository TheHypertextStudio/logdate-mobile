package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.download.ModelDownloadController
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.sherpa.internal.DualPassLiveCoordinator
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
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

/**
 * Desktop transcription service backed by Sherpa-ONNX JVM, delegating its
 * internal two-track live loop to [DualPassLiveCoordinator].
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
    private val accumulator = TranscriptAccumulator()

    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)
    private val terminalizer = TranscriptionSessionTerminalizer(_transcriptionFlow::emit)
    private val liveCoordinator =
        DualPassLiveCoordinator(
            streamBackend = DesktopSherpaStreamBackend(onlineRecognizer),
            vadBackend = DesktopSherpaVadBackend(vadProvider),
            accumulator = accumulator,
            terminalizer = terminalizer,
            refiner = DesktopRollingClauseRefiner(offlineRecognizer),
        )

    private var liveStream: DesktopSherpaStreamHandle? = null
    private var liveActive = false
    private var livePcmChannel: Channel<FloatArray>? = null
    private var liveDecoderJob: Job? = null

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
        scope.launch { offlineRecognizer.ensureInitialized() }

        accumulator.reset()
        liveCoordinator.clearRefinementBuffer()
        liveCoordinator.resetTiming()
        val acknowledgement = terminalizer.begin()
        if (acknowledgement != TranscriptionStartResult.Started) return acknowledgement

        val stream = DesktopSherpaStreamHandle(onlineRecognizer.createStream())
        liveStream = stream
        liveActive = true
        liveCoordinator.startRefinementWorker(scope)

        val pcmChan = Channel<FloatArray>(capacity = DESKTOP_PCM_CHANNEL_CAPACITY)
        livePcmChannel = pcmChan
        liveDecoderJob =
            scope.launch(Dispatchers.Default) {
                for (chunk in pcmChan) {
                    liveCoordinator.processSamples(stream, chunk)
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
        if (!liveActive) return _transcriptionFlow.replayCache.lastOrNull() ?: TranscriptionResult.Cancelled
        liveActive = false
        livePcmChannel?.close()
        liveDecoderJob?.join()
        livePcmChannel = null
        liveDecoderJob = null

        liveStream?.let { stream ->
            liveCoordinator.flushOnStop(stream)
            stream.release()
        }
        liveStream = null

        val drained = withTimeoutOrNull(DESKTOP_REFINEMENT_DRAIN_TIMEOUT_MS) { liveCoordinator.drainRefinementWorker() } != null
        if (!drained) liveCoordinator.cancelRefinementWorker()
        vadProvider.reset()
        accumulator.settleAllPending()

        val text = accumulator.build()
        val result =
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
        when (result) {
            is TranscriptionResult.Success -> terminalizer.complete(result)
            is TranscriptionResult.Error -> terminalizer.fail(result.reason)
            else -> terminalizer.cancel()
        }
        liveCoordinator.advanceStreamTiming()
        return result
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
        liveCoordinator.cancelRefinementWorker()
        liveCoordinator.clearRefinementBuffer()
        liveStream?.release()
        liveStream = null
        vadProvider.reset()
        terminalizer.cancel()
    }

    override fun getSupportedLanguages(): List<String> =
        if (modelManager.isRefinementModelReady()) {
            modelManager.refinementModelSpec().languages.ifEmpty { listOf("en-US") }
        } else {
            listOf("en-US")
        }

    override fun setLanguage(languageCode: String) {
        io.github.aakira.napier.Napier
            .d("Desktop Sherpa transcription language set request: $languageCode")
    }

    override suspend fun resetTranscription() {
        accumulator.reset()
        liveCoordinator.resetTiming()
    }

    override fun release() {
        liveActive = false
        livePcmChannel?.close()
        liveCoordinator.cancelRefinementWorker()
        liveCoordinator.clearRefinementBuffer()
        liveStream?.release()
        liveStream = null
        scope.cancel()
        onlineRecognizer.release()
        offlineRecognizer.release()
        vadProvider.release()
    }

    companion object {
        const val SAMPLE_RATE = DESKTOP_SAMPLE_RATE
    }
}
