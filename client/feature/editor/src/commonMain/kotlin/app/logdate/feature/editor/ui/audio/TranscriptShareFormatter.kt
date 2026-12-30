package app.logdate.feature.editor.ui.audio

import app.logdate.client.media.audio.transcription.TimedTranscript

/**
 * A single utterance within a shareable transcript, preserving timing when available.
 */
data class TranscriptSegment(
    val text: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
)

/**
 * Structured transcript payload ready to be previewed, copied, or shared.
 */
data class ShareableTranscript(
    val segments: List<TranscriptSegment> = emptyList(),
    val title: String? = null,
    val date: String? = null,
    val audioUri: String? = null,
) {
    val hasContent: Boolean
        get() = segments.any { it.text.isNotBlank() }

    companion object {
        fun fromPlainText(
            text: String?,
            title: String? = null,
            date: String? = null,
            audioUri: String? = null,
        ): ShareableTranscript =
            ShareableTranscript(
                segments =
                    text
                        ?.takeIf(String::isNotBlank)
                        ?.let { listOf(TranscriptSegment(it)) }
                        .orEmpty(),
                title = title,
                date = date,
                audioUri = audioUri,
            )

        fun fromTimedTranscript(
            transcript: TimedTranscript,
            title: String? = null,
            date: String? = null,
            audioUri: String? = null,
        ): ShareableTranscript =
            ShareableTranscript(
                segments =
                    transcript.utterances
                        .filter { it.text.isNotBlank() }
                        .map { utterance ->
                            TranscriptSegment(
                                text = utterance.text,
                                startMs = utterance.startMs,
                                endMs = utterance.endMs,
                            )
                        },
                title = title,
                date = date,
                audioUri = audioUri,
            )
    }
}

/**
 * Formats a [ShareableTranscript] into clean plain text ready for sharing or copying.
 */
object TranscriptShareFormatter {
    /**
     * Returns cleaned plain text containing optional title and date headers followed by
     * formatted segments, or `null` when no segment contains text.
     */
    fun format(transcript: ShareableTranscript): String? {
        val body = formatBody(transcript) ?: return null
        val headerParts = listOfNotNull(cleanSingleLine(transcript.title), cleanSingleLine(transcript.date))
        return if (headerParts.isEmpty()) {
            body
        } else {
            buildString {
                append(headerParts.joinToString(separator = "\n"))
                append("\n\n")
                append(body)
            }
        }
    }

    /**
     * Returns cleaned plain text for only the transcript segments without headers,
     * or `null` when no segment contains text.
     */
    fun formatBody(transcript: ShareableTranscript): String? =
        transcript.segments
            .mapNotNull { segment -> normalizeText(segment.text) }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = "\n\n")

    /**
     * Returns a single-line metadata summary combining [ShareableTranscript.title] and
     * [ShareableTranscript.date], or `null` when both are blank.
     */
    fun formatMetadata(transcript: ShareableTranscript): String? =
        listOfNotNull(cleanSingleLine(transcript.title), cleanSingleLine(transcript.date))
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = " \u00B7 ")

    private fun normalizeText(text: String): String? {
        if (text.isBlank()) return null
        val normalizedLines =
            text
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .lines()
                .map { line -> line.trim().replace(HORIZONTAL_WHITESPACE, " ") }
        val paragraphs = mutableListOf<String>()
        var blankPending = false
        for (line in normalizedLines) {
            if (line.isEmpty()) {
                if (paragraphs.isNotEmpty()) {
                    blankPending = true
                }
            } else {
                if (blankPending) {
                    paragraphs.add("")
                    blankPending = false
                }
                paragraphs.add(line)
            }
        }
        return paragraphs.joinToString(separator = "\n").takeIf { it.isNotBlank() }
    }

    private fun cleanSingleLine(value: String?): String? =
        value
            ?.replace(ALL_WHITESPACE, " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private val HORIZONTAL_WHITESPACE = Regex("[ \\t\\u00A0]+")
    private val ALL_WHITESPACE = Regex("\\s+")
}
