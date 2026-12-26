@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package app.logdate.client.media.audio.transcription

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.fileUrl
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPCMBuffer
import platform.Foundation.NSError
import platform.Speech.SFSpeechAudioBufferRecognitionRequest
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFTranscription
import platform.Speech.SFTranscriptionSegment
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * iOS implementation of [TranscriptionService] backed by Apple's on-device
 * Speech Recognition framework. No model download is required — the system
 * provides a high-quality on-device model for most languages out of the box.
 *
 * Live transcription requires [AVAudioEngine] buffer tapping, which conflicts
 * with the current [AVAudioRecorder]-based capture setup. File transcription
 * is the primary path: after a recording stops, the saved file is recognized in
 * pieces of less than a minute, on the device only. Pieces keep a long recording
 * out of memory, and let a try that was stopped carry on where it ended.
 *
 * Authorization: iOS shows the permission dialog on the first recognition
 * attempt. We don't pre-request it — if the user denies, the recognition task
 * returns an error which surfaces as a [TranscriptionResult.Error].
 */
internal class IosTranscriptionService(
    private val mediaFiles: MediaFileResolver,
) : TranscriptionService {
    private val _transcriptionFlow = MutableSharedFlow<TranscriptionResult>(replay = 1)
    private val unsupportedLiveResult = TranscriptionResult.Error(TranscriptionFailure.NotSupported)

    // SFSpeechRecognizer is stateful on the main thread; lazily created so it
    // initialises on the correct thread when first accessed.
    private val recognizer: SFSpeechRecognizer? by lazy { SFSpeechRecognizer() }

    override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = _transcriptionFlow.asSharedFlow()

    override suspend fun startLiveTranscription(): TranscriptionStartResult {
        // Live buffer-based transcription requires AVAudioEngine tapping,
        // which conflicts with AVAudioRecorder. File transcription via
        // transcribeAudioFile() is the primary path on iOS.
        _transcriptionFlow.emit(unsupportedLiveResult)
        return TranscriptionStartResult.Failed(TranscriptionFailure.NotSupported)
    }

    override suspend fun stopLiveTranscription(): TranscriptionResult = unsupportedLiveResult

    override suspend fun transcribeAudioFile(audioUri: String): TranscriptionResult = transcribe(audioUri, progress = null)

    override suspend fun transcribeAudioFile(
        audioUri: String,
        progress: FileTranscriptionProgress,
    ): TranscriptionResult = transcribe(audioUri, progress)

    private suspend fun transcribe(
        audioUri: String,
        progress: FileTranscriptionProgress?,
    ): TranscriptionResult {
        val url = mediaFiles.fileUrl(audioUri) ?: return TranscriptionResult.Error(TranscriptionFailure.AudioError)
        return try {
            val speech =
                withContext(Dispatchers.Main) { recognizer?.takeIf { it.isAvailable() } }
                    ?: return TranscriptionResult.Error(TranscriptionFailure.NotAvailable)
            val transcript =
                withContext(Dispatchers.Default) {
                    transcribeInPieces(
                        progress = progress,
                        nextPiece = IosRecordingReader(url)::pieceFrom,
                        recognize = { audio -> withContext(Dispatchers.Main) { recognize(speech, audio) } },
                    )
                }
            if (transcript.utterances.isEmpty()) {
                TranscriptionResult.Error(TranscriptionFailure.NoSpeechDetected)
            } else {
                TranscriptionResult.Success(text = transcript.plainText, timedTranscript = transcript, isFinal = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("iOS file transcription failed", e)
            TranscriptionResult.Error(TranscriptionFailure.Unknown)
        }
    }

    private suspend fun recognize(
        recognizer: SFSpeechRecognizer,
        audio: AVAudioPCMBuffer,
    ): TimedUtterance? =
        suspendCancellableCoroutine { cont ->
            val request = SFSpeechAudioBufferRecognitionRequest()
            // Force on-device recognition, so no audio leaves the device.
            request.requiresOnDeviceRecognition = true
            // We only need the final polished transcript, not partials.
            request.shouldReportPartialResults = false
            request.appendAudioPCMBuffer(audio)
            request.endAudio()
            val task =
                recognizer.recognitionTaskWithRequest(request) { result, error ->
                    if (!cont.isActive) return@recognitionTaskWithRequest
                    when {
                        // A quiet stretch of a long recording ends this way.
                        error?.isNoSpeech() == true -> cont.resume(null)

                        error != null -> cont.resumeWithException(Exception(error.localizedDescription))

                        // isFinal() is an ObjC getter exposed as a function in Kotlin/Native.
                        result?.isFinal() == true -> cont.resume(result.bestTranscription.toUtterance())
                    }
                }
            cont.invokeOnCancellation { task.cancel() }
        }

    private fun NSError.isNoSpeech(): Boolean = domain == SPEECH_ERROR_DOMAIN && code == NO_SPEECH_ERROR

    private fun SFTranscription.toUtterance(): TimedUtterance? {
        val text = formattedString.takeIf(String::isNotBlank) ?: return null
        val words =
            segments.filterIsInstance<SFTranscriptionSegment>().map { word ->
                val startMs = (word.timestamp * 1_000).toLong()
                TimedWord(
                    text = word.substring,
                    normalizedText = TimedTranscriptBuilder.normalize(word.substring),
                    startMs = startMs,
                    endMs = startMs + (word.duration * 1_000).toLong(),
                )
            }
        return TimedUtterance(
            text = text,
            startMs = words.firstOrNull()?.startMs ?: 0,
            endMs = words.maxOfOrNull { it.endMs } ?: 0,
            words = words,
        )
    }

    override suspend fun cancelTranscription() = Unit

    override fun getSupportedLanguages(): List<String> = listOf("en-US")

    override fun setLanguage(languageCode: String) = Unit

    // Live buffer transcription is not supported with the current AVAudioRecorder setup.
    override val supportsLiveTranscription: Boolean = false

    override val supportsFileTranscription: Boolean = true

    // Speech recognition is system-managed; no app-managed download is offered.
    override val offlineModelDownloadStatus: StateFlow<ModelDownloadStatus> =
        MutableStateFlow(ModelDownloadStatus.ManagedBySystem).asStateFlow()

    override suspend fun resetTranscription() {
        _transcriptionFlow.emit(TranscriptionResult.InProgress)
    }

    override fun release() = Unit

    private companion object {
        const val SPEECH_ERROR_DOMAIN = "kAFAssistantErrorDomain"
        const val NO_SPEECH_ERROR = 1110L
    }
}
