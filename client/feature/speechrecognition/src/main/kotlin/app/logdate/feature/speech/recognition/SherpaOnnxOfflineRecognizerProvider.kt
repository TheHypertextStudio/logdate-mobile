package app.logdate.feature.speech.recognition

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Manages the offline NVIDIA Parakeet TDT recognizer (`nemo_transducer`) used
 * for rolling per-pause clause refinement and file transcription recovery.
 */
class SherpaOnnxOfflineRecognizerProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var recognizer: OfflineRecognizer? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    /** Whether the Parakeet TDT model files are present on device. */
    val isAvailable: Boolean
        get() = modelManager.isRefinementModelReady()

    suspend fun ensureInitialized(): Boolean =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (recognizer != null) null else lifecycleGeneration
                } ?: return@withLock true

            val modelPath = modelManager.getRefinementModelPath() ?: return@withLock false
            val files = modelManager.resolveTransducerFiles(File(modelPath)) ?: return@withLock false

            Napier.d("Parakeet TDT model path: $modelPath")

            val config =
                OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig =
                        OfflineModelConfig(
                            transducer =
                                OfflineTransducerModelConfig(
                                    encoder = files.encoder,
                                    decoder = files.decoder,
                                    joiner = files.joiner,
                                ),
                            tokens = files.tokens,
                            modelType = "nemo_transducer",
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
                    Napier.e("Error releasing discarded Parakeet TDT recognizer", e)
                }
                return@withLock false
            }
            Napier.d("Parakeet TDT offline recognizer loaded")
            true
        }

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
                Napier.e("Error releasing Parakeet TDT recognizer", e)
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}
