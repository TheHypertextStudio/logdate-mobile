package app.logdate.feature.editor.ui.audio

/**
 * Formats an audio entry's transcript into clean plain text ready for sharing or copying.
 */
object TranscriptShareFormatter {
    /**
     * Returns cleaned plain text containing optional [title] and [date] headers followed by
     * [transcript], or `null` when [transcript] is blank.
     */
    fun format(
        transcript: String?,
        title: String? = null,
        date: String? = null,
    ): String? {
        val body = normalizeTranscript(transcript) ?: return null
        val headerParts = listOfNotNull(cleanSingleLine(title), cleanSingleLine(date))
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

    private fun normalizeTranscript(transcript: String?): String? {
        if (transcript.isNullOrBlank()) return null
        val normalizedLines =
            transcript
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
