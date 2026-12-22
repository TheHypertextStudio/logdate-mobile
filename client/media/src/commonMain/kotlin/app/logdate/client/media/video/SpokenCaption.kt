package app.logdate.client.media.video

import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.audio.transcription.TimedUtterance

/** A line or two of what someone says in a video, and when to show it. */
data class SpokenCaption(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

/** The caption to show at [positionMs], or null while nobody is speaking. */
fun List<SpokenCaption>.at(positionMs: Long): SpokenCaption? = lastOrNull { positionMs >= it.startMs }?.takeIf { positionMs < it.endMs }

/**
 * Breaks a transcript into captions short enough to read in one glance.
 *
 * The recognizer times whole utterances, so a long one is split between words and its time is shared
 * out by length. A caption stays a moment after the voice stops, unless the next one is due.
 */
internal fun TimedTranscript.toSpokenCaptions(): List<SpokenCaption> {
    val captions = utterances.sortedBy { it.startMs }.flatMap { it.toSpokenCaptions() }
    return captions.mapIndexed { index, caption ->
        val next = captions.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
        caption.copy(endMs = (caption.endMs + LINGER_MS).coerceAtMost(next).coerceAtLeast(caption.endMs))
    }
}

private fun TimedUtterance.toSpokenCaptions(): List<SpokenCaption> {
    val lines = text.captionLines()
    val length = lines.sumOf { it.length }
    var spoken = 0
    return lines.map { line ->
        val start = startMs + (endMs - startMs) * spoken / length
        spoken += line.length
        SpokenCaption(line, start, startMs + (endMs - startMs) * spoken / length)
    }
}

private fun String.captionLines(): List<String> {
    val lines = mutableListOf<String>()
    var line = ""
    for (word in split(WHITESPACE).filter(String::isNotEmpty)) {
        when {
            line.isEmpty() -> {
                line = word
            }

            line.length + 1 + word.length > MAX_CAPTION_LENGTH -> {
                lines += line
                line = word
            }

            else -> {
                line += " $word"
            }
        }
    }
    if (line.isNotEmpty()) lines += line
    return lines
}

private val WHITESPACE = Regex("\\s+")

/** Two lines of about 32 characters, the usual width of a caption on a phone. */
private const val MAX_CAPTION_LENGTH = 64
private const val LINGER_MS = 500L
