package app.logdate.client.media.audio.transcription

/** Lifecycle stage of a token or clause in a live transcript. */
enum class TranscriptTokenPhase {
    /** Emitted by the fast causal streaming pass and still subject to change. */
    STREAMING,

    /** Draft clause committed after a pause while the refinement pass decodes it. */
    REFINING,

    /** Finalized clause with no further recognition changes expected. */
    SETTLED,
}

/** One rendered word inside a live transcript clause. */
data class LiveTranscriptToken(
    val id: String,
    val text: String,
    val phase: TranscriptTokenPhase,
    val firstSeenEpochMs: Long,
    val revisedFromText: String? = null,
    val startMs: Long? = null,
    val endMs: Long? = null,
)

/** One clause tracked across streaming emission and in-place refinement. */
data class LiveTranscriptClause(
    val clauseId: Long,
    val tokens: List<LiveTranscriptToken>,
    val phase: TranscriptTokenPhase,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val phaseChangedEpochMs: Long = 0L,
    val wasRefined: Boolean = false,
) {
    val plainText: String
        get() = tokens.joinToString(" ") { it.text }.trim()
}

/** Structured live transcript snapshot delivered alongside plain text. */
data class LiveTranscriptFrame(
    val clauses: List<LiveTranscriptClause> = emptyList(),
    val revision: Long = 0L,
) {
    val plainText: String
        get() = clauses.mapNotNull { clause -> clause.plainText.takeIf { it.isNotEmpty() } }.joinToString(" ")
}
