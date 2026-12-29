package app.logdate.client.media.audio.sherpa

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Desktop counterpart of `SherpaOnnxOfflineRecognizerProvider`. Wraps the JVM
 * Sherpa-ONNX Parakeet TDT v3 recognizer (`nemo_transducer`) for rolling
 * per-pause clause refinement and post-recording transcription.
 */
internal class DesktopSherpaOfflineRecognizerProvider(
    private val modelManager: DesktopSherpaModelManager,
) {
    private var recognizer: OfflineRecognizer? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    val isAvailable: Boolean
        get() = modelManager.isRefinementModelReady()

    suspend fun ensureInitialized(): Boolean =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (recognizer != null) null else lifecycleGeneration
                } ?: return@withLock true
            val modelPath = modelManager.getRefinementModelPath() ?: return@withLock false

            Napier.d("Desktop Parakeet TDT model path: $modelPath")

            val transducerConfig =
                OfflineTransducerModelConfig
                    .builder()
                    .setEncoder("$modelPath/${DesktopSherpaModelManager.PARAKEET_ENCODER_NAME}")
                    .setDecoder("$modelPath/${DesktopSherpaModelManager.PARAKEET_DECODER_NAME}")
                    .setJoiner("$modelPath/${DesktopSherpaModelManager.PARAKEET_JOINER_NAME}")
                    .build()

            val modelConfig =
                OfflineModelConfig
                    .builder()
                    .setTransducer(transducerConfig)
                    .setTokens("$modelPath/${DesktopSherpaModelManager.PARAKEET_TOKENS_NAME}")
                    .setModelType("nemo_transducer")
                    .setNumThreads(4)
                    .setProvider("cpu")
                    .build()

            val config =
                OfflineRecognizerConfig
                    .builder()
                    .setFeatureConfig(
                        FeatureConfig
                            .builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setFeatureDim(80)
                            .build(),
                    ).setOfflineModelConfig(modelConfig)
                    .setDecodingMethod("greedy_search")
                    .build()

            val created =
                withContext(Dispatchers.IO) {
                    OfflineRecognizer(config)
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
                    Napier.e("Error releasing discarded desktop Parakeet TDT recognizer", e)
                }
                return@withLock false
            }
            Napier.d("Desktop Parakeet TDT recognizer loaded")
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
                Napier.e("Error releasing desktop Parakeet TDT recognizer", e)
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
