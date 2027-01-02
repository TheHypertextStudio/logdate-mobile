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
     * Fallback refinement pass used only when rolling per-clause refinement was
     * unavailable during live capture.
     */
    suspend fun refine(
        utterances: List<FloatArray>,
        streamingFallback: TranscriptionResult.Success,
    ) {
        try {
            withTimeout(REFINEMENT_TIMEOUT_MS) {
                if (!offlineRecognizerProvider.ensureInitialized()) {
                    Napier.w("Parakeet TDT not available for refinement; keeping streaming text")
                    terminalizer.complete(streamingFallback)
                    return@withTimeout
                }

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
                            liveFrame = refinedAccumulator.buildLiveFrame(),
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
                            liveFrame = refinedAccumulator.buildLiveFrame(),
                        )
                    },
                )
            }
        } catch (e: TimeoutCancellationException) {
            Napier.e("Refinement timed out; keeping streaming text", e)
            terminalizer.complete(streamingFallback)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Napier.e("Refinement pass ran out of memory; keeping streaming text", e)
            terminalizer.complete(streamingFallback)
        } catch (e: LinkageError) {
            Napier.e("Refinement pass hit a linkage error; keeping streaming text", e)
            terminalizer.complete(streamingFallback)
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
            } catch (e: OutOfMemoryError) {
                Napier.w("Parakeet TDT ran out of memory for file transcription; falling back to streaming recognizer", e)
                false
            } catch (e: LinkageError) {
                Napier.w("Parakeet TDT hit a linkage error for file transcription; falling back to streaming recognizer", e)
                false
            } catch (e: Exception) {
                Napier.w("Parakeet TDT failed to load for file transcription; falling back to streaming recognizer", e)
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
            recognizerProvider.getResult(localStream).text.takeIf(String::isNotBlank)
        } finally {
            localStream.release()
        }
    }

    private companion object {
        const val REFINEMENT_TIMEOUT_MS = 5 * 60_000L
    }
}

private class UnreadableAudioException(
    cause: Throwable,
) : Exception(cause)
