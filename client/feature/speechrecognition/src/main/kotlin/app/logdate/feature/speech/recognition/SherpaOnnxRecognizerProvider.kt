package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.models.SpeechModelArchitecture
import app.logdate.client.media.audio.models.SpeechModelSpec
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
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
 * Manages the lifecycle of the streaming Sherpa-ONNX recognizer dispatched on
 * [SpeechModelSpec.architecture].
 */
class SherpaOnnxRecognizerProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var recognizer: OnlineRecognizer? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    suspend fun ensureInitialized() =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (recognizer != null) null else lifecycleGeneration
                } ?: return@withLock

            val sttModelPath =
                withContext(modelLoadDispatcher) {
                    modelManager.getModelPath()
                } ?: throw IllegalStateException("Sherpa-ONNX STT model not available")
            val spec = modelManager.streamingModelSpec()
            val config = buildRecognizerConfig(spec, File(sttModelPath))

            Napier.d("STT model '${spec.id}' path: $sttModelPath")

            val createdRecognizer =
                withContext(modelLoadDispatcher) {
                    OnlineRecognizer(assetManager = null, config = config)
                }
            Napier.d("Sherpa-ONNX online recognizer loaded for model '${spec.id}'")

            val discarded =
                lifecycleLock.withLock {
                    if (lifecycleGeneration != generation) {
                        true
                    } else {
                        recognizer = createdRecognizer
                        false
                    }
                }
            if (discarded) {
                releaseSafely("recognizer") { createdRecognizer.release() }
            }
        }

    internal fun buildRecognizerConfig(
        spec: SpeechModelSpec,
        modelDir: File,
    ): OnlineRecognizerConfig {
        val modelConfig =
            when (val architecture = spec.architecture) {
                SpeechModelArchitecture.OnlineTransducer -> {
                    val files =
                        modelManager.resolveTransducerFiles(modelDir)
                            ?: throw IllegalStateException("Online transducer files missing at ${modelDir.absolutePath}")
                    OnlineModelConfig(
                        transducer =
                            OnlineTransducerModelConfig(
                                encoder = files.encoder,
                                decoder = files.decoder,
                                joiner = files.joiner,
                            ),
                        tokens = files.tokens,
                        numThreads = 2,
                        provider = "cpu",
                    )
                }

                else -> {
                    throw IllegalArgumentException(
                        "Unsupported online speech model architecture '$architecture' for model '${spec.id}'",
                    )
                }
            }
        return OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
            endpointConfig =
                EndpointConfig(
                    rule1 = EndpointRule(false, 1.4f, 0.0f),
                    rule2 = EndpointRule(true, 0.6f, 0.0f),
                    rule3 = EndpointRule(false, 0.0f, 20.0f),
                ),
            enableEndpoint = true,
            decodingMethod = "greedy_search",
        )
    }

    private fun requireRecognizer(): OnlineRecognizer =
        recognizer ?: throw IllegalStateException("Recognizer not initialized; call ensureInitialized() first")

    fun createStream(): OnlineStream = lifecycleLock.withLock { requireRecognizer().createStream() }

    fun isReady(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isReady(stream) }

    fun decode(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().decode(stream) }

    fun getResult(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().getResult(stream) }

    fun isEndpoint(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isEndpoint(stream) }

    fun reset(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().reset(stream) }

    internal fun release() {
        lifecycleLock.withLock {
            lifecycleGeneration++
            val oldRecognizer = recognizer
            recognizer = null
            oldRecognizer?.let { releaseSafely("recognizer") { it.release() } }
        }
    }

    private fun releaseSafely(
        name: String,
        action: () -> Unit,
    ) {
        try {
            action()
        } catch (e: Exception) {
            Napier.e("Error releasing Sherpa-ONNX $name", e)
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}
