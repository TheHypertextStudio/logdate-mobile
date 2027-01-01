package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.transcription.TimedTranscriptBuilder
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

internal const val DESKTOP_SAMPLE_RATE = 16_000
internal const val DESKTOP_REFINEMENT_DRAIN_TIMEOUT_MS = 5_000L
internal const val DESKTOP_PCM_CHANNEL_CAPACITY = 128
private const val MILLIS_PER_SECOND = 1_000L

internal fun desktopSamplesToMs(sampleCount: Long): Long = ((sampleCount * MILLIS_PER_SECOND) / DESKTOP_SAMPLE_RATE).coerceAtLeast(0L)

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
