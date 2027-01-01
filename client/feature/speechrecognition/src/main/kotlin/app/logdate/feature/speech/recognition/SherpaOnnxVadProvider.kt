package app.logdate.feature.speech.recognition

import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeechSegment
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Manages the lifecycle of a Silero VAD instance.
 *
 * Voice Activity Detection runs ahead of the speech recognizer to skip silence,
 * eliminate hallucinated tokens during pauses, and reduce CPU load. Speech segments
 * emitted by the VAD are forwarded to the recognizer downstream.
 *
 * Silero VAD expects audio in fixed [WINDOW_SIZE] sample chunks at [SAMPLE_RATE]Hz.
 */
class SherpaOnnxVadProvider(
    private val modelManager: SherpaOnnxModelManager,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private var vad: Vad? = null
    private val initMutex = Mutex()
    private val lifecycleLock = ReentrantLock()
    private var lifecycleGeneration = 0L

    suspend fun ensureInitialized() =
        initMutex.withLock {
            val generation =
                lifecycleLock.withLock {
                    if (vad != null) null else lifecycleGeneration
                } ?: return@withLock

            val modelPath =
                withContext(modelLoadDispatcher) {
                    modelManager.getVadModelPath()
                } ?: throw IllegalStateException("Silero VAD model not available")

            Napier.d("VAD model path: $modelPath")

            val config =
                VadModelConfig(
                    sileroVadModelConfig =
                        SileroVadModelConfig(
                            model = modelPath,
                            threshold = 0.5f,
                            minSilenceDuration = 0.45f,
                            minSpeechDuration = 0.25f,
                            windowSize = WINDOW_SIZE,
                            maxSpeechDuration = 20.0f,
                        ),
                    sampleRate = SAMPLE_RATE,
                    numThreads = 1,
                    provider = "cpu",
                )

            val created =
                withContext(modelLoadDispatcher) {
                    Vad(assetManager = null, config = config)
                }
            val discarded =
                lifecycleLock.withLock {
                    if (lifecycleGeneration != generation) {
                        true
                    } else {
                        vad = created
                        false
                    }
                }
            if (discarded) {
                try {
                    created.release()
                } catch (e: Exception) {
                    Napier.e("Error releasing discarded VAD", e)
                }
            } else {
                Napier.d("Silero VAD loaded")
            }
        }

    private fun requireVad(): Vad = vad ?: throw IllegalStateException("VAD not initialized; call ensureInitialized() first")

    /**
     * Feeds raw PCM samples to the VAD. Samples must be normalized to [-1, 1].
     *
     * Silero VAD expects exactly [WINDOW_SIZE] samples per call, so this method
     * chunks the input into window-sized pieces and feeds them sequentially.
     * Any trailing samples shorter than [WINDOW_SIZE] are buffered until enough
     * data arrives or [flush] is called.
     */
    fun acceptWaveform(samples: FloatArray) {
        if (samples.isEmpty()) return
        lifecycleLock.withLock {
            val v = requireVad()

            var offset = 0
            // If we have a partial buffer, top it up first
            if (pendingBufferLen > 0) {
                val needed = WINDOW_SIZE - pendingBufferLen
                val available = samples.size.coerceAtMost(needed)
                System.arraycopy(samples, 0, pendingBuffer, pendingBufferLen, available)
                pendingBufferLen += available
                offset += available
                if (pendingBufferLen == WINDOW_SIZE) {
                    v.acceptWaveform(pendingBuffer)
                    pendingBufferLen = 0
                }
            }

            // Feed full windows
            while (offset + WINDOW_SIZE <= samples.size) {
                val window = FloatArray(WINDOW_SIZE)
                System.arraycopy(samples, offset, window, 0, WINDOW_SIZE)
                v.acceptWaveform(window)
                offset += WINDOW_SIZE
            }

            // Buffer any remainder
            val remainder = samples.size - offset
            if (remainder > 0) {
                System.arraycopy(samples, offset, pendingBuffer, 0, remainder)
                pendingBufferLen = remainder
            }
        }
    }

    /**
     * Flushes any pending buffered samples (zero-padded) and finalizes any
     * in-progress speech segment. Call when audio capture stops.
     */
    fun flush() {
        lifecycleLock.withLock {
            val v = vad ?: return
            if (pendingBufferLen > 0) {
                // Zero-pad the trailing partial window
                for (i in pendingBufferLen until WINDOW_SIZE) {
                    pendingBuffer[i] = 0f
                }
                v.acceptWaveform(pendingBuffer)
                pendingBufferLen = 0
            }
            v.flush()
        }
    }

    fun isSpeechDetected(): Boolean = lifecycleLock.withLock { requireVad().isSpeechDetected() }

    fun isEmpty(): Boolean = lifecycleLock.withLock { requireVad().empty() }

    fun front(): SpeechSegment = lifecycleLock.withLock { requireVad().front() }

    fun pop() = lifecycleLock.withLock { requireVad().pop() }

    fun reset() {
        lifecycleLock.withLock {
            pendingBufferLen = 0
            vad?.reset()
        }
    }

    fun release() {
        lifecycleLock.withLock {
            lifecycleGeneration++
            val old = vad
            vad = null
            pendingBufferLen = 0
            try {
                old?.release()
            } catch (e: Exception) {
                Napier.e("Error releasing VAD", e)
            }
        }
    }

    private val pendingBuffer = FloatArray(WINDOW_SIZE)
    private var pendingBufferLen = 0

    companion object {
        const val SAMPLE_RATE = 16000
        const val WINDOW_SIZE = 512
    }
}
