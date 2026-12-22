package app.logdate.util

/**
 * Edits locale date and time patterns (CLDR/`java.time` syntax) without losing their locale order
 * and punctuation.
 *
 * Platforms give a locale's own pattern, such as "h:mm a" or "y年M月d日". These functions change
 * one aspect of it, the hour cycle or the year, and keep the rest as the locale wrote it.
 */
internal object DatePatterns {
    private const val DAY_PERIOD_FIELDS = "abB"
    private const val TWELVE_HOUR_FIELDS = "hK"
    private const val TWENTY_FOUR_HOUR_FIELDS = "Hk"
    private const val YEAR_FIELDS = "yuY"
    private const val DAY_FIELD = 'd'
    private const val MONTH_FIELD = 'M'
    private const val STANDALONE_MONTH_FIELD = 'L'

    /** Whether [pattern] shows hours on a 24-hour clock. */
    fun usesTwentyFourHour(pattern: String): Boolean = tokenize(pattern).any { it is Token.Field && it.letter in TWENTY_FOUR_HOUR_FIELDS }

    /**
     * Returns [pattern] with its hours on [hourCycle]. Converting to 24 hours drops the AM/PM
     * marker and the space before it. Converting to 12 hours adds one where [language] (an ISO 639
     * code) puts it: before the time in Chinese, Japanese and Korean, after it elsewhere.
     */
    fun withHourCycle(
        pattern: String,
        hourCycle: HourCycle,
        language: String = "",
    ): String {
        val tokens = tokenize(pattern)
        val is24Hour = tokens.any { it is Token.Field && it.letter in TWENTY_FOUR_HOUR_FIELDS }
        val is12Hour = tokens.any { it is Token.Field && it.letter in TWELVE_HOUR_FIELDS }
        return when (hourCycle) {
            HourCycle.TwentyFourHour -> if (is12Hour) toTwentyFourHour(tokens) else pattern
            HourCycle.TwelveHour -> if (is24Hour && !is12Hour) toTwelveHour(tokens, language) else pattern
        }
    }

    /**
     * Returns [pattern] without its year and the separators that belong to it, so "MMMM d, y"
     * becomes "MMMM d" and "y年M月d日" becomes "M月d日".
     */
    fun withoutYear(pattern: String): String {
        val tokens = tokenize(pattern).toMutableList()
        while (true) {
            val index = tokens.indexOfFirst { it is Token.Field && it.letter in YEAR_FIELDS }
            if (index < 0) break
            tokens.removeAt(index)
            // The year's own suffix, such as "年" or " 'г'.", goes with it.
            while (index < tokens.size && tokens[index] is Token.Literal) tokens.removeAt(index)
            // A year at the end also takes the separator that introduced it, such as ", ".
            if (index >= tokens.size) {
                while (tokens.isNotEmpty() && tokens.last() is Token.Literal) tokens.removeAt(tokens.lastIndex)
            }
        }
        return tokens.joinToString(separator = "") { it.text }
    }

    /**
     * Returns [pattern] without its day and the separators that belong to it, so "MMMM d, y"
     * becomes "LLLL y" and "y年M月d日" becomes "y年L月". The month stands alone, because some
     * languages name it differently beside a day.
     */
    fun monthAndYear(pattern: String): String {
        val tokens = tokenize(pattern).toMutableList()
        val day = tokens.indexOfFirst { it is Token.Field && it.letter == DAY_FIELD }
        if (day >= 0) {
            tokens.removeAt(day)
            while (day < tokens.size && tokens[day] is Token.Literal) tokens.removeAt(day)
        }
        return tokens
            .joinToString(separator = "") { token ->
                if (token is Token.Field && token.letter == MONTH_FIELD) token.copy(letter = STANDALONE_MONTH_FIELD).text else token.text
            }.trim()
    }

    private fun toTwentyFourHour(tokens: List<Token>): String {
        val result = tokens.toMutableList()
        var index = 0
        while (index < result.size) {
            val token = result[index]
            if (token is Token.Field && token.letter in DAY_PERIOD_FIELDS) {
                result.removeAt(index)
                when {
                    index > 0 && result[index - 1].isSpace() -> {
                        result.removeAt(index - 1)
                        index--
                    }

                    index < result.size && result[index].isSpace() -> {
                        result.removeAt(index)
                    }
                }
                continue
            }
            if (token is Token.Field && token.letter in TWELVE_HOUR_FIELDS) {
                result[index] = Token.Field('H', 2)
            }
            index++
        }
        return result.joinToString(separator = "") { it.text }
    }

    private fun toTwelveHour(
        tokens: List<Token>,
        language: String,
    ): String {
        val time =
            tokens.joinToString(separator = "") { token ->
                if (token is Token.Field && token.letter in TWENTY_FOUR_HOUR_FIELDS) "h" else token.text
            }
        return when (language) {
            "ja", "zh" -> "a$time"
            "ko" -> "a $time"
            else -> "$time a"
        }
    }

    private fun Token.isSpace(): Boolean = this is Token.Literal && !quoted && text.isNotEmpty() && text.all { it.isWhitespace() }

    private sealed interface Token {
        val text: String

        data class Field(
            val letter: Char,
            val width: Int,
        ) : Token {
            override val text: String get() = letter.toString().repeat(width)
        }

        data class Literal(
            override val text: String,
            val quoted: Boolean,
        ) : Token
    }

    private fun tokenize(pattern: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var index = 0
        while (index < pattern.length) {
            val char = pattern[index]
            when {
                char == '\'' -> {
                    val end = quotedEnd(pattern, index)
                    tokens += Token.Literal(pattern.substring(index, end), quoted = true)
                    index = end
                }

                char in 'a'..'z' || char in 'A'..'Z' -> {
                    var end = index
                    while (end < pattern.length && pattern[end] == char) end++
                    tokens += Token.Field(char, end - index)
                    index = end
                }

                else -> {
                    var end = index
                    while (end < pattern.length && pattern[end] != '\'' && !pattern[end].isAsciiLetter()) end++
                    tokens += Token.Literal(pattern.substring(index, end), quoted = false)
                    index = end
                }
            }
        }
        return tokens
    }

    /** Returns the index just past the quoted literal starting at [start]. `''` is an escaped quote. */
    private fun quotedEnd(
        pattern: String,
        start: Int,
    ): Int {
        var index = start + 1
        while (index < pattern.length) {
            if (pattern[index] == '\'') {
                if (index + 1 < pattern.length && pattern[index + 1] == '\'') {
                    index += 2
                    continue
                }
                return index + 1
            }
            index++
        }
        return pattern.length
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
}
