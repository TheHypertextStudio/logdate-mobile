package app.logdate.client.media.video

import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a player can say about the speech in its video. */
sealed interface VideoCaptionState {
    data object Off : VideoCaptionState

    data object Writing : VideoCaptionState

    data class Ready(
        val captions: List<SpokenCaption>,
    ) : VideoCaptionState

    data object NoSpeech : VideoCaptionState

    data object Failed : VideoCaptionState
}

/**
 * Captions for the speech in videos, written on this device by the same recognizer that writes voice
 * note transcripts. No sound or text leaves the device.
 *
 * Captions live in memory for the last [MAX_VIDEOS] videos and are written again after a restart, so
 * nothing a person deletes leaves its words behind.
 */
class VideoCaptions(
    private val hasSound: suspend (uri: String) -> Boolean,
    private val transcribe: suspend (uri: String) -> TranscriptionResult,
) {
    private val oneAtATime = Mutex()
    private val recent = LinkedHashMap<String, VideoCaptionState>()
    private val _shown = MutableStateFlow<Boolean?>(null)

    /** Whether the person turned captions on or off here. Null follows the system's caption setting. */
    val shown: StateFlow<Boolean?> = _shown.asStateFlow()

    fun show(shown: Boolean) {
        _shown.value = shown
    }

    /** Writes the captions for [uri], or returns the ones already written. Cancelling stops the work. */
    suspend fun captionsFor(uri: String): VideoCaptionState =
        oneAtATime.withLock {
            val state = recent.remove(uri) ?: write(uri)
            // A failure is not kept, so asking again tries again.
            if (state != VideoCaptionState.Failed) {
                recent[uri] = state
                if (recent.size > MAX_VIDEOS) recent.remove(recent.keys.first())
            }
            state
        }

    private suspend fun write(uri: String): VideoCaptionState {
        if (!hasSound(uri)) return VideoCaptionState.NoSpeech
        return when (val result = transcribe(uri)) {
            is TranscriptionResult.Success -> {
                val captions = result.timedTranscript?.toSpokenCaptions().orEmpty()
                when {
                    captions.isNotEmpty() -> VideoCaptionState.Ready(captions)
                    result.text.isBlank() -> VideoCaptionState.NoSpeech
                    else -> VideoCaptionState.Failed
                }
            }

            is TranscriptionResult.Error -> {
                if (result.reason == TranscriptionFailure.NoSpeechDetected) VideoCaptionState.NoSpeech else VideoCaptionState.Failed
            }

            TranscriptionResult.InProgress, TranscriptionResult.Cancelled -> {
                VideoCaptionState.Failed
            }
        }
    }

    private companion object {
        const val MAX_VIDEOS = 20
    }
}
