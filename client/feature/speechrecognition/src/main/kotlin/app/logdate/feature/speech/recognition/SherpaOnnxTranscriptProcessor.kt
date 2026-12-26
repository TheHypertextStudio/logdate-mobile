package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.transcription.FileSpeechTranscriber
import app.logdate.client.media.audio.transcription.FileTranscriptionProgress
import app.logdate.client.media.audio.transcription.SpokenSegment
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import app.logdate.client.media.audio.transcription.feedFileTranscriptionAudio
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal class SherpaOnnxTranscriptProcessor(
    private val audioDecoder: AudioDecoder,
    private val recognizerProvider: SherpaOnnxRecognizerProvider,
    private val offlineRecognizerProvider: SherpaOnnxOfflineRecognizerProvider,
    private val createFileVad: () -> SherpaOnnxVadProvider,
    private val terminalizer: TranscriptionSessionTerminalizer,
) {
    /**
     * The refinement pass. Walks the buffered VAD utterances in order, sending
     * each one through Whisper and replacing the corresponding portion of the
     * accumulator with the refined text. After every utterance, emits an
     * updated [TranscriptionResult.Success] so the UI can crossfade the change
     * in place — the user sees the transcript visibly correcting itself.
     */
    suspend fun refine(
        utterances: List<FloatArray>,
        streamingFallback: TranscriptionResult.Success,
    ) {
        try {
            withTimeout(REFINEMENT_TIMEOUT_MS) {
                // Make sure Whisper is actually loaded before we touch it
                if (!offlineRecognizerProvider.ensureInitialized()) {
                    Napier.w("Whisper not available for refinement; keeping streaming text")
                    terminalizer.complete(streamingFallback)
                    return@withTimeout
                }

                // Reset the accumulator so we can rebuild it utterance-by-utterance
                // with refined text. We do this AFTER the streaming Success was
                // emitted above, so the UI keeps showing the streaming text until
                // the first refined chunk arrives.
                val refinedAccumulator = TranscriptAccumulator()

                for (samples in utterances) {
                    currentCoroutineContext().ensureActive()

                    val result = offlineRecognizerProvider.transcribe(samples) ?: continue
                    if (result.text.isBlank()) continue

                    refinedAccumulator.addSegment(result.text)

                    terminalizer.progress(
                        TranscriptionResult.Success(
                            text = refinedAccumulator.build(),
                            timedTranscript = refinedAccumulator.buildTimedTranscript(),
                            isFinal = true,
                            isRefining = true,
                        ),
                    )
                }
                val refinedText = refinedAccumulator.build()
                terminalizer.complete(
                    if (refinedText.isBlank()) {
                        streamingFallback
                    } else {
                        TranscriptionResult.Success(
                            text = refinedText,
                            timedTranscript = refinedAccumulator.buildTimedTranscript(),
                            isFinal = true,
                            isRefining = false,
                        )
                    },
                )
            }
        } catch (e: TimeoutCancellationException) {
            Napier.e("Refinement timed out; keeping streaming text", e)
            terminalizer.complete(streamingFallback)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Refinement pass failed; keeping streaming text", e)
            terminalizer.complete(streamingFallback)
        }
    }

    suspend fun transcribeAudioFile(
        audioUri: String,
        progress: FileTranscriptionProgress? = null,
    ): TranscriptionResult =
        withContext(Dispatchers.Default) {
            val fileVad = createFileVad()
            try {
                fileVad.ensureInitialized()
                // Loaded with the first speech found, so a silent recording never loads it.
                var recognizer: (suspend (FloatArray) -> String?)? = null
                val transcriber =
                    FileSpeechTranscriber(
                        progress = progress,
                        nextSegment = { fileVad.nextSegment() },
                        recognize = { samples -> (recognizer ?: selectFileTranscriber().also { recognizer = it })(samples) },
                    )
                val audio = audioDecoder.decodeMono16kHz(audioUri).catch { throw UnreadableAudioException(it) }
                val hasSamples =
                    feedFileTranscriptionAudio(audio) { samples ->
                        fileVad.acceptWaveform(samples)
                        transcriber.recognizeFound()
                    }
                if (hasSamples) {
                    fileVad.flush()
                    transcriber.recognizeFound()
                }
                val transcript = transcriber.transcript
                if (transcript.utterances.isEmpty()) {
                    TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected)
                } else {
                    TranscriptionResult.Success(text = transcript.plainText, timedTranscript = transcript, isFinal = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnreadableAudioException) {
                Napier.e("Could not decode recorded audio", e)
                TranscriptionResult.Error(TranscriptionFailure.AudioError)
            } catch (e: Exception) {
                Napier.e("On-device file transcription failed", e)
                TranscriptionResult.Error(TranscriptionFailure.Unknown)
            } finally {
                fileVad.release()
            }
        }

    private fun SherpaOnnxVadProvider.nextSegment(): SpokenSegment? {
        if (isEmpty()) return null
        val segment = front()
        return SpokenSegment(segment.start, segment.samples.copyOf()).also { pop() }
    }

    private suspend fun selectFileTranscriber(): suspend (FloatArray) -> String? {
        val offlineReady =
            try {
                offlineRecognizerProvider.ensureInitialized()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.w("Whisper failed to load for file transcription; falling back to streaming recognizer", e)
                false
            }
        return if (offlineReady) {
            { offlineRecognizerProvider.transcribe(it)?.text?.trim() }
        } else {
            recognizerProvider.ensureInitialized()
            ::transcribeStreamingUtterance
        }
    }

    private suspend fun transcribeStreamingUtterance(samples: FloatArray): String? {
        if (samples.isEmpty()) return null
        val localStream = recognizerProvider.createStream()
        return try {
            localStream.acceptWaveform(samples, SherpaOnnxRecognizerProvider.SAMPLE_RATE)
            localStream.inputFinished()
            while (recognizerProvider.isReady(localStream)) {
                currentCoroutineContext().ensureActive()
                recognizerProvider.decode(localStream)
            }
            currentCoroutineContext().ensureActive()
            recognizerProvider
                .getResult(localStream)
                .text
                .takeIf(String::isNotBlank)
                ?.let(recognizerProvider::addPunctuation)
        } finally {
            localStream.release()
        }
    }

    private companion object {
        const val REFINEMENT_TIMEOUT_MS = 5 * 60_000L
    }
}

/** The recording itself could not be read, as opposed to a fault while recognizing it. */
private class UnreadableAudioException(
    cause: Throwable,
) : Exception(cause)
