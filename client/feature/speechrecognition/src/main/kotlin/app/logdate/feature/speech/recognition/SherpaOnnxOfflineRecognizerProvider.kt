package app.logdate.feature.speech.recognition

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Manages the lifecycle of the offline Whisper small.en recognizer used for the
 * refinement pass of two-pass transcription.
 *
 * Whisper produces dramatically better accuracy and native punctuation compared
 * to the streaming Zipformer, but it operates on full audio segments rather than
 * a live stream. This provider is used after a recording is captured (or while
 * a captured recording is being polished progressively) to rewrite the streaming
 * output with higher-quality text.
 *
 * The model is **not bundled** with the app — it is downloaded on demand and
 * placed at the path returned by [SherpaOnnxModelManager.getWhisperModelPath].
 * If the model is not available, [isAvailable] returns false and the caller
 * should fall back to streaming-only transcription.
 */
class SherpaOnnxOfflineRecognizerProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var recognizer: OfflineRecognizer? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    /** Whether the Whisper model files are present on device. */
    val isAvailable: Boolean
        get() = modelManager.isWhisperModelReady()

    /**
     * Eagerly loads the Whisper recognizer into memory. Safe to call multiple times.
     * Returns false if the model is not available on device.
     *
     * Call this once the recording is underway or finishing so the model is hot by the
     * time refinement runs without competing with recording startup.
     */
    suspend fun ensureInitialized(): Boolean =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (recognizer != null) null else lifecycleGeneration
                } ?: return@withLock true

            val modelPath = modelManager.getWhisperModelPath() ?: return@withLock false

            Napier.d("Whisper model path: $modelPath")

            val config =
                OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig =
                        OfflineModelConfig(
                            whisper =
                                OfflineWhisperModelConfig(
                                    encoder = "$modelPath/${SherpaOnnxModelManager.WHISPER_ENCODER_NAME}",
                                    decoder = "$modelPath/${SherpaOnnxModelManager.WHISPER_DECODER_NAME}",
                                    language = "en",
                                    task = "transcribe",
                                ),
                            tokens = "$modelPath/${SherpaOnnxModelManager.WHISPER_TOKENS_NAME}",
                            // Whisper benefits from more threads since each utterance is decoded
                            // independently. 4 threads keeps refinement responsive on modern
                            // mid-range Android devices without starving the streaming pass.
                            numThreads = 4,
                            provider = "cpu",
                        ),
                    decodingMethod = "greedy_search",
                )

            val created =
                withContext(modelLoadDispatcher) {
                    OfflineRecognizer(assetManager = null, config = config)
                }
            val published =
                lifecycleLock.withLock {
                    if (lifecycleGeneration != generation) {
                        false
                    } else {
                        recognizer = created
                        true
                    }
                }
            if (!published) {
                try {
                    created.release()
                } catch (e: Exception) {
                    Napier.e("Error releasing discarded Whisper recognizer", e)
                }
                return@withLock false
            }
            Napier.d("Whisper offline recognizer loaded")
            true
        }

    /**
     * Transcribes a single audio chunk. The chunk should be at most ~30 seconds
     * long — Whisper's context window. Longer audio must be pre-segmented (the
     * VAD pipeline does this naturally per utterance).
     *
     * Returns null if the recognizer is not initialized.
     */
    suspend fun transcribe(samples: FloatArray): OfflineRecognizerResult? {
        if (samples.isEmpty()) return null
        return withContext(Dispatchers.Default) {
            lifecycleLock.withLock {
                val r = recognizer ?: return@withContext null
                val stream = r.createStream()
                try {
                    stream.acceptWaveform(samples, SAMPLE_RATE)
                    r.decode(stream)
                    r.getResult(stream)
                } finally {
                    stream.release()
                }
            }
        }
    }

    fun release() {
        lifecycleLock.withLock {
            lifecycleGeneration++
            val old = recognizer
            recognizer = null
            try {
                old?.release()
            } catch (e: Exception) {
                Napier.e("Error releasing Whisper recognizer", e)
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000

        /**
         * Maximum samples Whisper can process in a single chunk.
         * Whisper has a hard 30-second context window at 16kHz.
         */
        const val MAX_CHUNK_SAMPLES = 30 * SAMPLE_RATE
    }
}
