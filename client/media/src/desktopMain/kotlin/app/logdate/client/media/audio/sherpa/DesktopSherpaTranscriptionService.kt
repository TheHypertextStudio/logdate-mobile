package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.download.ModelDownloadController
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.transcription.FileSpeechTranscriber
import app.logdate.client.media.audio.transcription.FileTranscriptionProgress
import app.logdate.client.media.audio.transcription.SpokenSegment
import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
import app.logdate.client.media.audio.transcription.feedFileTranscriptionAudio
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Desktop transcription service backed by Sherpa-ONNX JVM. Unlike Android,
 * desktop runs *post-recording* refinement only — no live streaming pass.
 * Desktop users typically dictate longer-form things and can wait the few
 * extra seconds for a polished result, so the implementation is much
 * smaller than the streaming Zipformer + Whisper two-pass on mobile.
 *
 * Flow:
 *   1. The user records normally via `DesktopAudioRecordingManager` (writes WAV).
 *   2. After stop, `transcribeAudioFile` reads the WAV about a second at a time,
 *      segments it through the VAD, and runs each segment through Whisper.
 *   3. Refined results stream out of [getTranscriptionFlow] one segment at
 *      a time, so the UI can show the transcript filling in.
 *
 * Live transcription methods are no-ops because there's no streaming pass
 * on desktop yet — the service reports `supportsLiveTranscription = false`.
 */
internal class DesktopSherpaTranscriptionService(
    private val modelManager: DesktopSherpaModelManager = DesktopSherpaModelManager(),
    private val vadProvider: DesktopSherpaVadProvider = DesktopSherpaVadProvider(modelManager),
    private val offlineRecognizer: DesktopSherpaOfflineRecognizerProvider =
        DesktopSherpaOfflineRecognizerProvider(modelManager),
    private val wavDecoder: DesktopWavDecoder = DesktopWavDecoder(),
) : TranscriptionService {
    private val unsupportedLiveResult = TranscriptionResult.Error(TranscriptionFailure.NotSupported)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fileTranscriptionMutex = Mutex()

    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)

    private val modelDownload =
        ModelDownloadController(
            request = modelManager.whisperDownloadRequest(),
            scope = scope,
            isReady = { modelManager.checkWhisperModelReady() },
            download = { modelManager.downloadWhisperModel() },
        )

    override val offlineModelDownloadStatus: StateFlow<ModelDownloadStatus> = modelDownload.status

    override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = _transcriptionFlow.asSharedFlow()

    override suspend fun warmUp() {
        offlineRecognizer.ensureInitialized()
        vadProvider.ensureInitialized()
    }

    override fun checkOfflineModelAvailability() = modelDownload.checkAvailability()

    override fun startOfflineModelDownload() = modelDownload.startDownload()

    // Desktop has no live streaming pass yet — the recording manager writes
    // a WAV file straight to disk and we transcribe after stop. The Android
    // streaming Zipformer would also work in principle, but skipping it
    // keeps the desktop dependency footprint small and lets refinement run
    // entirely against post-recording audio.
    override val supportsLiveTranscription: Boolean = false

    override val supportsFileTranscription: Boolean = true

    override suspend fun startLiveTranscription(): TranscriptionStartResult =
        TranscriptionStartResult.Failed(TranscriptionFailure.NotSupported)

    override suspend fun stopLiveTranscription(): TranscriptionResult = unsupportedLiveResult

    override suspend fun transcribeAudioFile(audioUri: String): TranscriptionResult = transcribe(audioUri, progress = null)

    override suspend fun transcribeAudioFile(
        audioUri: String,
        progress: FileTranscriptionProgress,
    ): TranscriptionResult = transcribe(audioUri, progress)

    private suspend fun transcribe(
        audioUri: String,
        progress: FileTranscriptionProgress?,
    ): TranscriptionResult =
        fileTranscriptionMutex.withLock {
            try {
                if (!offlineRecognizer.ensureInitialized() || !vadProvider.ensureInitialized()) {
                    return@withLock TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
                }
                val transcript = recognizeSpeech(audioUri, ShownProgress(progress))
                if (transcript.utterances.isEmpty()) {
                    return@withLock TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected)
                }
                TranscriptionResult
                    .Success(text = transcript.plainText, timedTranscript = transcript, isFinal = true)
                    .also { _transcriptionFlow.emit(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnreadableAudioException) {
                Napier.e("Could not read the recording", e)
                TranscriptionResult.Error(TranscriptionFailure.AudioError)
            } catch (e: Exception) {
                Napier.e("Desktop file transcription failed", e)
                TranscriptionResult.Error(TranscriptionFailure.Unknown)
            }
        }

    /** Reads the recording a little at a time, and recognizes each run of speech as soon as it ends. */
    private suspend fun recognizeSpeech(
        audioUri: String,
        progress: FileTranscriptionProgress,
    ): TimedTranscript {
        val transcriber =
            FileSpeechTranscriber(
                progress = progress,
                nextSegment = ::nextSegment,
                recognize = { samples -> offlineRecognizer.transcribe(samples)?.text?.trim() },
            )
        try {
            val audio = wavDecoder.streamMono16kHz(audioUri).catch { throw UnreadableAudioException(it) }
            val hasSamples =
                feedFileTranscriptionAudio(audio) { samples ->
                    vadProvider.acceptWaveform(samples)
                    transcriber.recognizeFound()
                }
            if (!hasSamples) throw UnreadableAudioException(null)
            vadProvider.flush()
            transcriber.recognizeFound()
        } finally {
            vadProvider.reset()
        }
        return transcriber.transcript
    }

    private fun nextSegment(): SpokenSegment? {
        if (vadProvider.isEmpty()) return null
        val segment = vadProvider.front()
        return SpokenSegment(segment.start, segment.samples.copyOf()).also { vadProvider.pop() }
    }

    /** Shows the words as they are recognized, and passes them on to be saved. */
    private inner class ShownProgress(
        private val saved: FileTranscriptionProgress?,
    ) : FileTranscriptionProgress {
        override val resumeFrom: TimedTranscript? get() = saved?.resumeFrom

        override suspend fun report(transcript: TimedTranscript) {
            _transcriptionFlow.emit(
                TranscriptionResult.Success(text = transcript.plainText, timedTranscript = transcript, isRefining = true),
            )
            saved?.report(transcript)
        }
    }

    private class UnreadableAudioException(
        cause: Throwable?,
    ) : Exception(cause)

    override suspend fun cancelTranscription() = Unit

    override fun getSupportedLanguages(): List<String> = listOf("en-US")

    override fun setLanguage(languageCode: String) {
        Napier.d("Desktop Sherpa transcription language set request: $languageCode (only en-US supported)")
    }

    override suspend fun resetTranscription() = Unit

    override fun release() {
        scope.cancel()
        offlineRecognizer.release()
        vadProvider.release()
    }
}
