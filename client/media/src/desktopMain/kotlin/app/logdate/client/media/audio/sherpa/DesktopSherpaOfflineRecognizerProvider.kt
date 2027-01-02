package app.logdate.client.media.audio.sherpa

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Desktop JVM wrapper around an offline Sherpa-ONNX recognizer dispatched on
 * [SpeechModelSpec.architecture].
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
            val spec = modelManager.refinementModelSpec()
            Napier.d("Desktop offline model '${spec.id}' path: $modelPath")

            val config = buildRecognizerConfig(spec, File(modelPath))
            val created =
                modelManager.guardRefinementModelLoad(spec) {
                    withContext(Dispatchers.IO) { OfflineRecognizer(config) }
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
                    Napier.e("Error releasing discarded desktop offline recognizer", e)
                }
                return@withLock false
            }
            Napier.d("Desktop offline recognizer loaded for model '${spec.id}'")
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
                    buildNemoTransducerConfig(spec, modelDir, provider)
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
        return OfflineRecognizerConfig
            .builder()
            .setFeatureConfig(
                FeatureConfig
                    .builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setFeatureDim(spec.featureDim)
                    .build(),
            ).setOfflineModelConfig(modelConfig)
            .setDecodingMethod("greedy_search")
            .build()
    }

    private fun buildNemoTransducerConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig
            .builder()
            .setTransducer(
                OfflineTransducerModelConfig
                    .builder()
                    .setEncoder(resolveModelFile(modelDir, spec.requiredFiles, "encoder"))
                    .setDecoder(resolveModelFile(modelDir, spec.requiredFiles, "decoder"))
                    .setJoiner(resolveModelFile(modelDir, spec.requiredFiles, "joiner"))
                    .build(),
            ).setTokens(resolveTokensFile(modelDir, spec.requiredFiles))
            .setModelType("nemo_transducer")
            .setNumThreads(4)
            .setProvider(provider)
            .setDebug(false)
            .build()

    private fun buildWhisperConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig
            .builder()
            .setWhisper(
                OfflineWhisperModelConfig
                    .builder()
                    .setEncoder(resolveModelFile(modelDir, spec.requiredFiles, "encoder"))
                    .setDecoder(resolveModelFile(modelDir, spec.requiredFiles, "decoder"))
                    .build(),
            ).setTokens(resolveTokensFile(modelDir, spec.requiredFiles))
            .setNumThreads(4)
            .setProvider(provider)
            .setDebug(false)
            .build()

    private fun buildSenseVoiceConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig
            .builder()
            .setSenseVoice(
                OfflineSenseVoiceModelConfig
                    .builder()
                    .setModel(resolveModelFile(modelDir, spec.requiredFiles, "model"))
                    .setInverseTextNormalization(true)
                    .build(),
            ).setTokens(resolveTokensFile(modelDir, spec.requiredFiles))
            .setNumThreads(4)
            .setProvider(provider)
            .setDebug(false)
            .build()

    private fun buildMoonshineConfig(
        spec: SpeechModelSpec,
        modelDir: File,
        provider: String,
    ): OfflineModelConfig =
        OfflineModelConfig
            .builder()
            .setMoonshine(
                OfflineMoonshineModelConfig
                    .builder()
                    .setPreprocessor(resolveModelFile(modelDir, spec.requiredFiles, "preprocess"))
                    .setEncoder(resolveModelFile(modelDir, spec.requiredFiles, "encode"))
                    .setUncachedDecoder(resolveModelFile(modelDir, spec.requiredFiles, "uncached_decode"))
                    .setCachedDecoder(resolveModelFile(modelDir, spec.requiredFiles, "cached_decode"))
                    .build(),
            ).setTokens(resolveTokensFile(modelDir, spec.requiredFiles))
            .setNumThreads(4)
            .setProvider(provider)
            .setDebug(false)
            .build()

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
                Napier.e("Error releasing desktop offline recognizer", e)
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}

internal fun resolveOfflineExecutionProvider(modelDir: File): String {
    val ortConfig = modelDir.resolve("ort.config")
    if (!ortConfig.isFile && modelDir.listFiles()?.any { it.isFile && it.name.endsWith(".weights") } == true) {
        runCatching { ortConfig.writeText("SessionConfig.session.disable_prepacking=1\n") }
            .onFailure { Napier.w("Could not write ort.config for ${modelDir.absolutePath}", it) }
    }
    return if (ortConfig.isFile) "cpu:${ortConfig.absolutePath}" else "cpu"
}

internal fun resolveModelFile(
    dir: File,
    requiredFiles: List<String>,
    token: String,
): String {
    val match =
        requiredFiles.firstOrNull { it.contains(token) && it.endsWith(".onnx") }?.let(dir::resolve)?.takeIf(File::isFile)
            ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.contains(token) && it.extension == "onnx" }
    return requireNotNull(match) { "Missing '$token' ONNX file in ${dir.absolutePath}" }.absolutePath
}

internal fun resolveTokensFile(
    dir: File,
    requiredFiles: List<String>,
): String {
    val match =
        requiredFiles.firstOrNull { it.endsWith("tokens.txt") }?.let(dir::resolve)?.takeIf(File::isFile)
            ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith("tokens.txt") }
    return requireNotNull(match) { "Missing tokens.txt file in ${dir.absolutePath}" }.absolutePath
}
