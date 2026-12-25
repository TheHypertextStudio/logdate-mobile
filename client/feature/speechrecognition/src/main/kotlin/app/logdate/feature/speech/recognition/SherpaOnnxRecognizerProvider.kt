package app.logdate.feature.speech.recognition

import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlinePunctuation
import com.k2fsa.sherpa.onnx.OnlinePunctuationConfig
import com.k2fsa.sherpa.onnx.OnlinePunctuationModelConfig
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
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Manages the lifecycle of Sherpa-ONNX recognizer and punctuation models.
 *
 * This class owns recognizer and punctuation initialization using an injected
 * [SherpaOnnxModelManager]. It exposes thin delegates over [OnlineRecognizer]
 * so callers don't need to hold direct references to the native objects.
 */
class SherpaOnnxRecognizerProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var recognizer: OnlineRecognizer? = null
    private var punctuation: OnlinePunctuation? = null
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

            Napier.d("STT model path: $sttModelPath")

            val config =
                OnlineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig =
                        OnlineModelConfig(
                            transducer =
                                OnlineTransducerModelConfig(
                                    encoder = "$sttModelPath/encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
                                    decoder = "$sttModelPath/decoder-epoch-99-avg-1-chunk-16-left-128.onnx",
                                    joiner = "$sttModelPath/joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
                                ),
                            tokens = "$sttModelPath/tokens.txt",
                            numThreads = 2,
                            provider = "cpu",
                        ),
                    // VAD handles primary silence-based segmentation; these rules act as
                    // a safety fallback so the recognizer still finalizes utterances if
                    // a speech segment from the VAD runs unusually long without a clear
                    // semantic boundary.
                    endpointConfig =
                        EndpointConfig(
                            rule1 = EndpointRule(false, 1.5f, 0.0f),
                            rule2 = EndpointRule(true, 0.8f, 0.0f),
                            rule3 = EndpointRule(false, 0.0f, 30.0f),
                        ),
                    enableEndpoint = true,
                    decodingMethod = "greedy_search",
                )

            val createdRecognizer =
                withContext(modelLoadDispatcher) {
                    OnlineRecognizer(assetManager = null, config = config)
                }
            Napier.d("Sherpa-ONNX recognizer loaded from $sttModelPath")

            val punctModelPath =
                withContext(modelLoadDispatcher) {
                    modelManager.getPunctuationModelPath()
                }
            val createdPunctuation =
                if (punctModelPath != null) {
                    Napier.d("Punctuation model path: $punctModelPath")
                    val punctConfig =
                        OnlinePunctuationConfig(
                            model =
                                OnlinePunctuationModelConfig(
                                    cnnBilstm = "$punctModelPath/model.onnx",
                                    bpeVocab = "$punctModelPath/bpe.vocab",
                                    numThreads = 1,
                                    provider = "cpu",
                                ),
                        )
                    withContext(modelLoadDispatcher) {
                        OnlinePunctuation(assetManager = null, config = punctConfig)
                    }.also {
                        Napier.d("Sherpa-ONNX punctuation model loaded from $punctModelPath")
                    }
                } else {
                    Napier.w("Punctuation model not available; transcription will lack punctuation")
                    null
                }

            val discarded =
                lifecycleLock.withLock {
                    if (lifecycleGeneration != generation) {
                        true
                    } else {
                        recognizer = createdRecognizer
                        punctuation = createdPunctuation
                        false
                    }
                }
            if (discarded) {
                releaseSafely("recognizer") { createdRecognizer.release() }
                createdPunctuation?.let { releaseSafely("punctuation") { it.release() } }
            }
        }

    private fun requireRecognizer(): OnlineRecognizer =
        recognizer ?: throw IllegalStateException("Recognizer not initialized; call ensureInitialized() first")

    fun createStream(): OnlineStream = lifecycleLock.withLock { requireRecognizer().createStream() }

    fun isReady(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isReady(stream) }

    fun decode(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().decode(stream) }

    fun getResult(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().getResult(stream) }

    fun isEndpoint(stream: OnlineStream): Boolean = lifecycleLock.withLock { requireRecognizer().isEndpoint(stream) }

    fun reset(stream: OnlineStream) = lifecycleLock.withLock { requireRecognizer().reset(stream) }

    fun addPunctuation(text: String): String =
        lifecycleLock.withLock {
            try {
                val lowered = text.lowercase()
                punctuation?.addPunctuation(lowered) ?: lowered
            } catch (e: Exception) {
                Napier.e("Punctuation model error, returning raw text", e)
                text
            }
        }

    internal fun release() {
        lifecycleLock.withLock {
            lifecycleGeneration++
            val oldRecognizer = recognizer
            val oldPunctuation = punctuation
            recognizer = null
            punctuation = null
            oldRecognizer?.let { releaseSafely("recognizer") { it.release() } }
            oldPunctuation?.let { releaseSafely("punctuation") { it.release() } }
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
