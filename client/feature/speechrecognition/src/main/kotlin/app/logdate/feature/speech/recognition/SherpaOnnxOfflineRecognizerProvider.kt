package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.models.SpeechModelArchitecture
import app.logdate.client.media.audio.models.SpeechModelSpec
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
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
 * Manages the offline Sherpa-ONNX recognizer dispatched on
 * [SpeechModelSpec.architecture].
 */
class SherpaOnnxOfflineRecognizerProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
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
            val spec = modelManager.refinementModelSpec()
            val config = buildRecognizerConfig(spec, File(modelPath))

            Napier.d("Offline model '${spec.id}' path: $modelPath")

            val created =
                modelManager.guardRefinementModelLoad(spec) {
                    withContext(modelLoadDispatcher) {
                        OfflineRecognizer(assetManager = null, config = config)
                    }
                } ?: return@withLock false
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
                    Napier.e("Error releasing discarded offline recognizer", e)
                }
                return@withLock false
            }
            Napier.d("Offline recognizer loaded for model '${spec.id}'")
            true
        }

    internal fun buildRecognizerConfig(
        spec: SpeechModelSpec,
        modelDir: File,
    ): OfflineRecognizerConfig {
        val provider = resolveOfflineExecutionProvider(modelDir)
        val modelConfig =
            when (val architecture = spec.architecture) {
                SpeechModelArchitecture.NemoTransducer -> {
                    buildNemoTransducerConfig(modelDir, provider)
                }

                SpeechModelArchitecture.Whisper -> {
                    buildWhisperConfig(spec, modelDir, provider)
                }

                SpeechModelArchitecture.SenseVoice -> {
                    buildSenseVoiceConfig(spec, modelDir, provider)
                }

                SpeechModelArchitecture.Moonshine -> {
                    buildMoonshineConfig(spec, modelDir, provider)
                }

                else -> {
                    throw IllegalArgumentException(
                        "Unsupported offline speech model architecture '$architecture' for model '${spec.id}'",
                    )
                }
            }
        return OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = spec.featureDim),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search",
        )
    }

    private fun buildNemoTransducerConfig(
        modelDir: File,
        provider: String,
    ): OfflineModelConfig {
        val files =
            modelManager.resolveTransducerFiles(modelDir)
                ?: throw IllegalStateException("Transducer files missing at ${modelDir.absolutePath}")
        return OfflineModelConfig(
            transducer =
                OfflineTransducerModelConfig(
                    encoder = files.encoder,
                    decoder = files.decoder,
                    joiner = files.joiner,
                ),
            tokens = files.tokens,
            modelType = "nemo_transducer",
            numThreads = 4,
            provider = provider,
        )
    }

    private fun buildWhisperConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig(
            whisper =
                OfflineWhisperModelConfig(
                    encoder = requireOnnx(modelDir, spec, "encoder"),
                    decoder = requireOnnx(modelDir, spec, "decoder"),
                ),
            tokens = requireTokens(modelDir, spec),
            numThreads = 4,
            provider = provider,
        )

    private fun buildSenseVoiceConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig(
            senseVoice =
                OfflineSenseVoiceModelConfig(
                    model = requireOnnx(modelDir, spec, "model"),
                    useInverseTextNormalization = true,
                ),
            tokens = requireTokens(modelDir, spec),
            numThreads = 4,
            provider = provider,
        )

    private fun buildMoonshineConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig(
            moonshine =
                OfflineMoonshineModelConfig(
                    preprocessor = requireOnnx(modelDir, spec, "preprocess"),
                    encoder = requireOnnx(modelDir, spec, "encode"),
                    uncachedDecoder = requireOnnx(modelDir, spec, "uncached_decode"),
                    cachedDecoder = requireOnnx(modelDir, spec, "cached_decode"),
                ),
            tokens = requireTokens(modelDir, spec),
            numThreads = 4,
            provider = provider,
        )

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
                Napier.e("Error releasing offline recognizer", e)
            }
        }
    }

    private fun requireOnnx(
        dir: File,
        spec: SpeechModelSpec,
        token: String,
    ): String =
        requireNotNull(SherpaOnnxModelManager.findOnnxFile(dir, token, spec.requiredFiles)) {
            "Missing '$token' ONNX file in ${dir.absolutePath}"
        }

    private fun requireTokens(
        dir: File,
        spec: SpeechModelSpec,
    ): String =
        requireNotNull(SherpaOnnxModelManager.findTokensFile(dir, spec.requiredFiles)) {
            "Missing tokens.txt file in ${dir.absolutePath}"
        }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}

/**
 * Uses the model directory's `ort.config` when present so ONNX Runtime keeps
 * external weight sidecars memory-mapped instead of prepacking them onto the
 * native heap.
 */
internal fun resolveOfflineExecutionProvider(modelDir: File): String {
    val ortConfig = modelDir.resolve("ort.config")
    if (!ortConfig.isFile && modelDir.listFiles()?.any { it.isFile && it.name.endsWith(".weights") } == true) {
        runCatching { ortConfig.writeText("SessionConfig.session.disable_prepacking=1\n") }
            .onFailure { Napier.w("Could not write ort.config for ${modelDir.absolutePath}", it) }
    }
    return if (ortConfig.isFile) "cpu:${ortConfig.absolutePath}" else "cpu"
}
