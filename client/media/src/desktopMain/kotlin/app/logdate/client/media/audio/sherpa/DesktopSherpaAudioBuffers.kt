package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.transcription.TimedTranscriptBuilder
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

internal const val DESKTOP_SAMPLE_RATE = 16_000
internal const val DESKTOP_PRE_ROLL_SAMPLES = 4_000
internal const val DESKTOP_SILENCE_TAIL_SAMPLES = 9_600
internal const val DESKTOP_REFINEMENT_DRAIN_TIMEOUT_MS = 5_000L
internal const val DESKTOP_REFINEMENT_CHANNEL_CAPACITY = 64
internal const val DESKTOP_PCM_CHANNEL_CAPACITY = 128
internal const val MILLIS_PER_SECOND = 1_000L
internal val DESKTOP_SILENCE_CHUNK = FloatArray(512)

internal fun desktopSamplesToMs(sampleCount: Long): Long = ((sampleCount * MILLIS_PER_SECOND) / DESKTOP_SAMPLE_RATE).coerceAtLeast(0L)

internal data class PendingDesktopSegment(
    val clauseId: Long,
    val startMs: Long,
    val durationMs: Long,
    val samples: FloatArray,
)

/** Fixed-size circular buffer preserving speech onset audio before VAD triggers. */
internal class DesktopPreRollBuffer(
    private val capacity: Int = DESKTOP_PRE_ROLL_SAMPLES,
) {
    private val ring = FloatArray(capacity)
    private var writePos = 0
    private var count = 0

    fun append(samples: FloatArray) {
        for (sample in samples) {
            ring[writePos] = sample
            writePos = (writePos + 1) % capacity
            if (count < capacity) count++
        }
    }

    fun drain(): FloatArray {
        if (count == 0) return floatArrayOf()
        val out = FloatArray(count)
        val start = if (count < capacity) 0 else writePos
        for (index in 0 until count) {
            out[index] = ring[(start + index) % capacity]
        }
        writePos = 0
        count = 0
        return out
    }

    fun clear() {
        writePos = 0
        count = 0
    }
}

internal suspend fun transcribeDesktopAudioFile(
    audioUri: String,
    offlineRecognizer: DesktopSherpaOfflineRecognizerProvider,
    vadProvider: DesktopSherpaVadProvider,
    wavDecoder: DesktopWavDecoder,
    onEmit: suspend (TranscriptionResult) -> Unit,
): TranscriptionResult {
    try {
        if (!offlineRecognizer.ensureInitialized() || !vadProvider.ensureInitialized()) {
            return TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
        }
        val samples = wavDecoder.decodeToMono16kHz(audioUri)
        if (samples == null || samples.isEmpty()) {
            return TranscriptionResult.Error(TranscriptionFailure.AudioError)
        }

        val fileAccumulator = TranscriptAccumulator()
        try {
            vadProvider.acceptWaveform(samples)
            vadProvider.flush()
            while (!vadProvider.isEmpty()) {
                val segment = vadProvider.front()
                vadProvider.pop()
                val result = offlineRecognizer.transcribe(segment.samples) ?: continue
                if (result.text.isBlank()) continue
                val utterance =
                    TimedTranscriptBuilder.buildUtterance(
                        text = result.text,
                        utteranceStartMs = desktopSamplesToMs(segment.start.toLong()),
                        utteranceConsumedMs = desktopSamplesToMs(segment.samples.size.toLong()),
                        tokens = result.tokens.toList(),
                        timestampsSeconds = result.timestamps.toList(),
                    )
                fileAccumulator.addSegment(result.text, utterance)
                onEmit(
                    TranscriptionResult.Success(
                        text = fileAccumulator.build(),
                        timedTranscript = fileAccumulator.buildTimedTranscript(),
                        isFinal = false,
                        isRefining = true,
                        liveFrame = fileAccumulator.buildLiveFrame(),
                    ),
                )
            }
        } finally {
            vadProvider.reset()
        }

        val finalResult =
            TranscriptionResult.Success(
                text = fileAccumulator.build(),
                timedTranscript = fileAccumulator.buildTimedTranscript(),
                isFinal = true,
                isRefining = false,
                liveFrame = fileAccumulator.buildLiveFrame(),
            )
        onEmit(finalResult)
        return finalResult
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.e("Desktop file transcription failed", e)
        return TranscriptionResult.Error(TranscriptionFailure.Unknown)
    }
}
