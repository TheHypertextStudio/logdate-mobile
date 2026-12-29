package app.logdate.client.media.audio.transcription

/**
 * Computes a bounded word-level diff between a streaming draft clause and its
 * refined replacement so unchanged tokens retain their identity and entrance
 * timestamp while only corrected words animate.
 */
object TranscriptClauseDiffer {
    const val MAX_CLAUSE_TOKENS = 128

    /** Aligns live streaming updates, preserving IDs on stable prefix words. */
    fun updateStreamingTokens(
        clauseId: Long,
        previous: List<LiveTranscriptToken>,
        nextText: String,
        revision: Long,
        nowMs: Long,
    ): List<LiveTranscriptToken> {
        val nextWords = splitWords(nextText)
        if (nextWords.isEmpty()) return emptyList()
        return nextWords.mapIndexed { index, word ->
            val prior = previous.getOrNull(index)
            if (prior != null && prior.text == word) {
                prior.copy(phase = TranscriptTokenPhase.STREAMING)
            } else {
                LiveTranscriptToken(
                    id = "c$clauseId-t$index-r$revision",
                    text = word,
                    phase = TranscriptTokenPhase.STREAMING,
                    firstSeenEpochMs = nowMs,
                )
            }
        }
    }

    /**
     * Reconciles a draft clause against a refined utterance via bounded Myers
     * diffing (`O(ND)`). Unchanged words keep their original `id` and
     * `firstSeenEpochMs`. Replaced or inserted words transition to
     * [TranscriptTokenPhase.SETTLED] with [LiveTranscriptToken.revisedFromText]
     * populated so the UI morphs only changed spans.
     */
    fun diffToSettled(
        clauseId: Long,
        previous: List<LiveTranscriptToken>,
        refinedText: String,
        utterance: TimedUtterance?,
        revision: Long,
        nowMs: Long,
    ): List<LiveTranscriptToken> {
        val nextWords = splitWords(refinedText)
        if (nextWords.isEmpty()) return emptyList()
        val timedWords = utterance?.words.orEmpty()
        if (previous.isEmpty()) {
            return freshSettledTokens(clauseId, nextWords, timedWords, revision, nowMs)
        }

        val oldWords = previous.map { it.text }
        val ops =
            if (oldWords.size > MAX_CLAUSE_TOKENS || nextWords.size > MAX_CLAUSE_TOKENS) {
                boundedPrefixSuffixOps(oldWords, nextWords)
            } else {
                myersDiffOps(oldWords, nextWords)
            }

        return applyDiffOps(
            clauseId = clauseId,
            previous = previous,
            oldWords = oldWords,
            nextWords = nextWords,
            timedWords = timedWords,
            ops = ops,
            revision = revision,
            nowMs = nowMs,
        )
    }

    private fun freshSettledTokens(
        clauseId: Long,
        words: List<String>,
        timedWords: List<app.logdate.client.media.audio.transcription.TimedWord>,
        revision: Long,
        nowMs: Long,
    ): List<LiveTranscriptToken> =
        words.mapIndexed { index, word ->
            val timing = timedWords.getOrNull(index)
            LiveTranscriptToken(
                id = "c$clauseId-t$index-r$revision",
                text = word,
                phase = TranscriptTokenPhase.SETTLED,
                firstSeenEpochMs = nowMs,
                startMs = timing?.startMs,
                endMs = timing?.endMs,
            )
        }

    private fun applyDiffOps(
        clauseId: Long,
        previous: List<LiveTranscriptToken>,
        oldWords: List<String>,
        nextWords: List<String>,
        timedWords: List<app.logdate.client.media.audio.transcription.TimedWord>,
        ops: List<DiffOp>,
        revision: Long,
        nowMs: Long,
    ): List<LiveTranscriptToken> {
        val result = ArrayList<LiveTranscriptToken>(nextWords.size)
        var oldIndex = 0
        var newIndex = 0
        var opIndex = 0

        while (opIndex < ops.size) {
            if (ops[opIndex] == DiffOp.EQUAL) {
                val prior = previous[oldIndex]
                val timing = timedWords.getOrNull(newIndex)
                result +=
                    prior.copy(
                        phase = TranscriptTokenPhase.SETTLED,
                        revisedFromText = null,
                        startMs = timing?.startMs ?: prior.startMs,
                        endMs = timing?.endMs ?: prior.endMs,
                    )
                oldIndex++
                newIndex++
                opIndex++
                continue
            }

            val deleted = mutableListOf<String>()
            val inserted = mutableListOf<String>()
            while (opIndex < ops.size && ops[opIndex] != DiffOp.EQUAL) {
                if (ops[opIndex] == DiffOp.DELETE) {
                    deleted += oldWords[oldIndex++]
                } else {
                    inserted += nextWords[newIndex++]
                }
                opIndex++
            }
            appendReplacedTokens(result, clauseId, newIndex - inserted.size, deleted, inserted, timedWords, revision, nowMs)
        }
        return result
    }

    private fun appendReplacedTokens(
        result: MutableList<LiveTranscriptToken>,
        clauseId: Long,
        firstInsertedIndex: Int,
        deleted: List<String>,
        inserted: List<String>,
        timedWords: List<app.logdate.client.media.audio.transcription.TimedWord>,
        revision: Long,
        nowMs: Long,
    ) {
        val replacedText = deleted.joinToString(" ")
        inserted.forEachIndexed { localIdx, word ->
            val targetIndex = firstInsertedIndex + localIdx
            val timing = timedWords.getOrNull(targetIndex)
            result +=
                LiveTranscriptToken(
                    id = "c$clauseId-t$targetIndex-r$revision",
                    text = word,
                    phase = TranscriptTokenPhase.SETTLED,
                    firstSeenEpochMs = nowMs,
                    revisedFromText = if (deleted.isNotEmpty() || inserted.isNotEmpty()) replacedText else null,
                    startMs = timing?.startMs,
                    endMs = timing?.endMs,
                )
        }
    }

    internal fun splitWords(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split(WHITESPACE).filter { it.isNotEmpty() }
    }

    private enum class DiffOp { EQUAL, DELETE, INSERT }

    private fun boundedPrefixSuffixOps(
        oldWords: List<String>,
        newWords: List<String>,
    ): List<DiffOp> {
        var prefix = 0
        val minSize = minOf(oldWords.size, newWords.size)
        while (prefix < minSize && oldWords[prefix] == newWords[prefix]) prefix++
        var suffix = 0
        while (suffix < minSize - prefix &&
            oldWords[oldWords.size - 1 - suffix] == newWords[newWords.size - 1 - suffix]
        ) {
            suffix++
        }
        val ops = ArrayList<DiffOp>(oldWords.size + newWords.size)
        repeat(prefix) { ops += DiffOp.EQUAL }
        repeat(oldWords.size - prefix - suffix) { ops += DiffOp.DELETE }
        repeat(newWords.size - prefix - suffix) { ops += DiffOp.INSERT }
        repeat(suffix) { ops += DiffOp.EQUAL }
        return ops
    }

    private fun myersDiffOps(
        oldWords: List<String>,
        newWords: List<String>,
    ): List<DiffOp> {
        val max = oldWords.size + newWords.size
        if (max == 0) return emptyList()
        val trace = buildMyersTrace(oldWords, newWords, max)
        return backtrackMyersTrace(trace, oldWords.size, newWords.size, max)
    }

    private fun buildMyersTrace(
        oldWords: List<String>,
        newWords: List<String>,
        max: Int,
    ): List<IntArray> {
        val n = oldWords.size
        val m = newWords.size
        val v = IntArray(2 * max + 1)
        val trace = ArrayList<IntArray>()
        for (d in 0..max) {
            trace += v.copyOf()
            for (k in -d..d step 2) {
                var x =
                    if (k == -d || (k != d && v[max + k - 1] < v[max + k + 1])) {
                        v[max + k + 1]
                    } else {
                        v[max + k - 1] + 1
                    }
                var y = x - k
                while (x < n && y < m && oldWords[x] == newWords[y]) {
                    x++
                    y++
                }
                v[max + k] = x
                if (x >= n && y >= m) return trace
            }
        }
        return trace
    }

    private fun backtrackMyersTrace(
        trace: List<IntArray>,
        n: Int,
        m: Int,
        offset: Int,
    ): List<DiffOp> {
        val reversed = ArrayList<DiffOp>(offset)
        var x = n
        var y = m
        for (d in trace.lastIndex downTo 0) {
            val snapshot = trace[d]
            val k = x - y
            val prevK =
                when {
                    d == 0 -> 0
                    k == -d || (k != d && snapshot[offset + k - 1] < snapshot[offset + k + 1]) -> k + 1
                    else -> k - 1
                }
            val prevX = if (d == 0) 0 else snapshot[offset + prevK]
            val prevY = prevX - prevK
            while (x > prevX && y > prevY) {
                reversed += DiffOp.EQUAL
                x--
                y--
            }
            if (d > 0) {
                if (x == prevX) {
                    reversed += DiffOp.INSERT
                    y--
                } else {
                    reversed += DiffOp.DELETE
                    x--
                }
            }
        }
        reversed.reverse()
        return reversed
    }

    private val WHITESPACE = Regex("\\s+")
}
