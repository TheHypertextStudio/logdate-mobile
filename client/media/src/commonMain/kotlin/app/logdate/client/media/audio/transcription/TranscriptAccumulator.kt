package app.logdate.client.media.audio.transcription

/**
 * Accumulates clause-indexed transcript segments and a rolling streaming tail
 * into both a plain-text transcript and a structured [LiveTranscriptFrame].
 *
 * Committed clauses can be replaced in place by a higher-accuracy refinement
 * pass without disturbing newer clauses that are still streaming.
 */
class TranscriptAccumulator {
    private val committedClauses = mutableListOf<CommittedClause>()
    private var streamingClause: LiveTranscriptClause? = null
    private var nextId = 1L
    private var revision = 0L

    fun nextClauseId(): Long = nextId++

    fun addSegment(
        text: String,
        utterance: TimedUtterance? = null,
    ) {
        val trimmed = text.trim()
        val clauseId = streamingClause?.clauseId ?: nextClauseId()
        streamingClause = null
        if (trimmed.isEmpty() && utterance == null) return
        revision++
        val tokens =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = clauseId,
                previous = emptyList(),
                refinedText = trimmed,
                utterance = utterance,
                revision = revision,
                nowMs = 0L,
            )
        committedClauses +=
            CommittedClause(
                clauseId = clauseId,
                text = trimmed,
                utterance = utterance,
                liveClause =
                    LiveTranscriptClause(
                        clauseId = clauseId,
                        tokens = tokens,
                        phase = TranscriptTokenPhase.SETTLED,
                        startMs = utterance?.startMs ?: 0L,
                        endMs = utterance?.endMs ?: 0L,
                    ),
            )
    }

    fun setPartial(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            streamingClause = null
            return
        }
        val activeId = streamingClause?.clauseId ?: nextId
        updateStreamingTail(clauseId = activeId, text = trimmed, startMs = streamingClause?.startMs ?: 0L, nowMs = 0L)
    }

    fun updateStreamingTail(
        clauseId: Long,
        text: String,
        startMs: Long = 0L,
        nowMs: Long = 0L,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            if (streamingClause?.clauseId == clauseId) {
                streamingClause = null
            }
            return
        }
        val existing = streamingClause?.takeIf { it.clauseId == clauseId }
        revision++
        val tokens =
            TranscriptClauseDiffer.updateStreamingTokens(
                clauseId = clauseId,
                previous = existing?.tokens.orEmpty(),
                nextText = trimmed,
                revision = revision,
                nowMs = nowMs,
            )
        streamingClause =
            LiveTranscriptClause(
                clauseId = clauseId,
                tokens = tokens,
                phase = TranscriptTokenPhase.STREAMING,
                startMs = startMs,
                endMs = startMs,
            )
    }

    fun commitDraftClause(
        clauseId: Long,
        text: String,
        utterance: TimedUtterance? = null,
        willRefine: Boolean = false,
        nowMs: Long = 0L,
    ) {
        val trimmed = text.trim()
        val priorTokens =
            streamingClause
                ?.takeIf { it.clauseId == clauseId }
                ?.tokens
                .orEmpty()
        if (streamingClause?.clauseId == clauseId) {
            streamingClause = null
        }
        if (trimmed.isEmpty()) return

        val phase = if (willRefine) TranscriptTokenPhase.REFINING else TranscriptTokenPhase.SETTLED
        revision++
        val tokens =
            if (willRefine) {
                TranscriptClauseDiffer
                    .updateStreamingTokens(
                        clauseId = clauseId,
                        previous = priorTokens,
                        nextText = trimmed,
                        revision = revision,
                        nowMs = nowMs,
                    ).map { it.copy(phase = TranscriptTokenPhase.REFINING) }
            } else {
                TranscriptClauseDiffer.diffToSettled(
                    clauseId = clauseId,
                    previous = priorTokens,
                    refinedText = trimmed,
                    utterance = utterance,
                    revision = revision,
                    nowMs = nowMs,
                )
            }
        val entry =
            CommittedClause(
                clauseId = clauseId,
                text = trimmed,
                utterance = utterance,
                liveClause =
                    LiveTranscriptClause(
                        clauseId = clauseId,
                        tokens = tokens,
                        phase = phase,
                        startMs = utterance?.startMs ?: 0L,
                        endMs = utterance?.endMs ?: 0L,
                        phaseChangedEpochMs = nowMs,
                    ),
            )
        val existingIndex = committedClauses.indexOfFirst { it.clauseId == clauseId }
        if (existingIndex >= 0) {
            committedClauses[existingIndex] = entry
        } else {
            committedClauses += entry
            committedClauses.sortBy { it.clauseId }
        }
        if (clauseId >= nextId) nextId = clauseId + 1
    }

    fun replaceWithRefinedClause(
        clauseId: Long,
        refinedText: String,
        utterance: TimedUtterance? = null,
        nowMs: Long = 0L,
    ) {
        val trimmed = refinedText.trim()
        if (trimmed.isEmpty()) return
        val existingIndex = committedClauses.indexOfFirst { it.clauseId == clauseId }
        val priorTokens =
            when {
                existingIndex >= 0 -> committedClauses[existingIndex].liveClause.tokens
                streamingClause?.clauseId == clauseId -> streamingClause?.tokens.orEmpty()
                else -> emptyList()
            }
        if (streamingClause?.clauseId == clauseId) {
            streamingClause = null
        }
        revision++
        val tokens =
            TranscriptClauseDiffer.diffToSettled(
                clauseId = clauseId,
                previous = priorTokens,
                refinedText = trimmed,
                utterance = utterance,
                revision = revision,
                nowMs = nowMs,
            )
        val updated =
            CommittedClause(
                clauseId = clauseId,
                text = trimmed,
                utterance = utterance ?: if (existingIndex >= 0) committedClauses[existingIndex].utterance else null,
                liveClause =
                    LiveTranscriptClause(
                        clauseId = clauseId,
                        tokens = tokens,
                        phase = TranscriptTokenPhase.SETTLED,
                        startMs = utterance?.startMs ?: priorTokens.firstOrNull()?.startMs ?: 0L,
                        endMs = utterance?.endMs ?: priorTokens.lastOrNull()?.endMs ?: 0L,
                        phaseChangedEpochMs = nowMs,
                        wasRefined = priorTokens.isNotEmpty(),
                    ),
            )
        if (existingIndex >= 0) {
            committedClauses[existingIndex] = updated
        } else {
            committedClauses += updated
            committedClauses.sortBy { it.clauseId }
        }
        if (clauseId >= nextId) nextId = clauseId + 1
    }

    fun settleAllPending() {
        for (index in committedClauses.indices) {
            val clause = committedClauses[index]
            if (clause.liveClause.phase != TranscriptTokenPhase.SETTLED) {
                committedClauses[index] =
                    clause.copy(
                        liveClause =
                            clause.liveClause.copy(
                                phase = TranscriptTokenPhase.SETTLED,
                                tokens = clause.liveClause.tokens.map { it.copy(phase = TranscriptTokenPhase.SETTLED) },
                            ),
                    )
            }
        }
    }

    fun build(): String {
        val base = committedClauses.joinToString(" ") { it.text }
        val partial = streamingClause?.plainText.orEmpty()
        return if (partial.isNotBlank()) {
            if (base.isNotBlank()) "$base $partial" else partial
        } else {
            base
        }
    }

    fun buildTimedTranscript(): TimedTranscript? =
        committedClauses
            .mapNotNull { it.utterance }
            .takeIf { it.isNotEmpty() }
            ?.let(::TimedTranscript)

    fun buildLiveFrame(): LiveTranscriptFrame {
        val clauses =
            buildList(committedClauses.size + if (streamingClause != null) 1 else 0) {
                committedClauses.forEach { add(it.liveClause) }
                streamingClause?.let(::add)
            }
        return LiveTranscriptFrame(clauses = clauses, revision = revision)
    }

    fun reset() {
        committedClauses.clear()
        streamingClause = null
        nextId = 1L
        revision = 0L
    }

    private data class CommittedClause(
        val clauseId: Long,
        val text: String,
        val utterance: TimedUtterance?,
        val liveClause: LiveTranscriptClause,
    )
}
