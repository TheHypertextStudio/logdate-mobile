package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.models.SpeechModelArchitecture
import app.logdate.client.media.audio.models.SpeechModelSpec
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizerResult
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Desktop JVM wrapper around a streaming Sherpa-ONNX recognizer dispatched by [SpeechModelSpec.architecture]. */
internal class DesktopSherpaOnlineRecognizerProvider(
    private val modelManager: DesktopSherpaModelManager,
) {
    private var recognizer: OnlineRecognizer? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    val isAvailable: Boolean
        get() = modelManager.isStreamingModelReady()

    suspend fun ensureInitialized(): Boolean =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (recognizer != null) null else lifecycleGeneration
                } ?: return@withLock true
            val modelPath = modelManager.getStreamingModelPath() ?: return@withLock false
            val spec = modelManager.streamingModelSpec()
            val config = buildRecognizerConfig(spec, File(modelPath))
            val created = withContext(Dispatchers.IO) { OnlineRecognizer(config) }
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
                runCatching { created.release() }
                    .onFailure { Napier.e("Error releasing discarded desktop streaming recognizer", it) }
                return@withLock false
            }
            Napier.d("Desktop streaming recognizer loaded for model '${spec.id}'")
            true
        }

    internal fun buildRecognizerConfig(
        spec: SpeechModelSpec,
        modelDir: File,
    ): OnlineRecognizerConfig {
        val modelConfig =
            when (val architecture = spec.architecture) {
                SpeechModelArchitecture.OnlineTransducer -> {
                    val encoder = resolveModelFile(modelDir, spec.requiredFiles, "encoder")
                    val decoder = resolveModelFile(modelDir, spec.requiredFiles, "decoder")
                    val joiner = resolveModelFile(modelDir, spec.requiredFiles, "joiner")
                    val tokens = resolveTokensFile(modelDir, spec.requiredFiles)
                    OnlineModelConfig
                        .builder()
                        .setTransducer(
                            OnlineTransducerModelConfig
                                .builder()
                                .setEncoder(encoder)
                                .setDecoder(decoder)
                                .setJoiner(joiner)
                                .build(),
                        ).setTokens(tokens)
                        .setNumThreads(2)
                        .setProvider("cpu")
                        .setDebug(false)
                        .build()
                }

                else -> {
                    throw IllegalArgumentException(
                        "Unsupported online speech model architecture '$architecture' for model '${spec.id}'",
                    )
                }
            }
        return OnlineRecognizerConfig
            .builder()
            .setFeatureConfig(
                FeatureConfig
                    .builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setFeatureDim(80)
                    .build(),
            ).setOnlineModelConfig(modelConfig)
            .setEndpointConfig(buildEndpointConfig())
            .setEnableEndpoint(true)
            .setDecodingMethod("greedy_search")
            .build()
    }

    private fun buildEndpointConfig(): EndpointConfig =
        EndpointConfig
            .builder()
            .setRule1(
                EndpointRule
                    .builder()
                    .setMustContainNonSilence(false)
                    .setMinTrailingSilence(1.4f)
                    .setMinUtteranceLength(0f)
                    .build(),
            ).setRule2(
                EndpointRule
                    .builder()
                    .setMustContainNonSilence(true)
                    .setMinTrailingSilence(0.6f)
                    .setMinUtteranceLength(0f)
                    .build(),
            ).setRule3(
                EndpointRule
                    .builder()
                    .setMustContainNonSilence(false)
                    .setMinTrailingSilence(0f)
                    .setMinUtteranceLength(20f)
                    .build(),
            ).build()

    fun createStream(): OnlineStream = lifecycleLock.withLock { requireRecognizer().createStream() }

    fun isReady(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isReady(stream) }

    fun decode(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().decode(stream) }

    fun getResult(stream: OnlineStream): OnlineRecognizerResult = lifecycleLock.withLock { requireRecognizer().getResult(stream) }

    fun isEndpoint(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isEndpoint(stream) }

    fun reset(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().reset(stream) }

    fun release() {
        lifecycleLock.withLock {
            lifecycleGeneration++
            val old = recognizer
            recognizer = null
            runCatching { old?.release() }
                .onFailure { Napier.e("Error releasing desktop streaming recognizer", it) }
        }
    }

    private fun requireRecognizer(): OnlineRecognizer =
        recognizer ?: throw IllegalStateException("Desktop streaming recognizer not initialized")

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
