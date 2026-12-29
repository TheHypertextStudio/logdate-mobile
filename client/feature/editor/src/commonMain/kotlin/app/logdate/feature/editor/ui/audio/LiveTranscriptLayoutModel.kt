package app.logdate.feature.editor.ui.audio

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import app.logdate.client.media.audio.transcription.LiveTranscriptClause
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.LiveTranscriptToken
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase

internal data class PositionedToken(
    val token: LiveTranscriptToken,
    val startChar: Int,
    val endChar: Int,
    val localStartMs: Long,
)

internal data class PositionedClause(
    val clauseId: Long,
    val phase: TranscriptTokenPhase,
    val startChar: Int,
    val endChar: Int,
    val phaseChangedMs: Long,
    val wasRefined: Boolean,
)

internal data class TranscriptParagraphModel(
    val text: String,
    val tokens: List<PositionedToken>,
    val clauses: List<PositionedClause>,
    val isLatest: Boolean,
    val hasActiveStreaming: Boolean,
)

internal fun buildParagraphModels(
    text: String,
    liveFrame: LiveTranscriptFrame?,
    isRefining: Boolean,
): List<TranscriptParagraphModel> =
    if (liveFrame == null || liveFrame.clauses.isEmpty()) {
        buildPlainParagraphModels(text, isRefining)
    } else {
        buildClauseParagraphModels(liveFrame.clauses)
    }

private fun buildPlainParagraphModels(
    text: String,
    isRefining: Boolean,
): List<TranscriptParagraphModel> {
    val chunks = text.split(PARAGRAPH_BREAK).map { it.trim() }.filter { it.isNotEmpty() }
    return chunks.mapIndexed { index, chunk ->
        val words = chunk.split(WHITESPACE).filter { it.isNotEmpty() }
        val builder = StringBuilder()
        val phase = if (isRefining && index == chunks.lastIndex) TranscriptTokenPhase.REFINING else TranscriptTokenPhase.SETTLED
        val tokens =
            words.mapIndexed { wordIndex, word ->
                if (wordIndex > 0) builder.append(' ')
                val start = builder.length
                builder.append(word)
                PositionedToken(LiveTranscriptToken("p$index-w$wordIndex", word, phase, 0L), start, builder.length, 0L)
            }
        val clauses =
            if (builder.isEmpty()) {
                emptyList()
            } else {
                listOf(PositionedClause(index.toLong() + 1L, phase, 0, builder.length, 0L, wasRefined = false))
            }
        TranscriptParagraphModel(builder.toString(), tokens, clauses, isLatest = index == chunks.lastIndex, hasActiveStreaming = false)
    }
}

private fun buildClauseParagraphModels(clauses: List<LiveTranscriptClause>): List<TranscriptParagraphModel> {
    val grouped = mutableListOf<MutableList<LiveTranscriptClause>>()
    var current = mutableListOf<LiveTranscriptClause>()
    clauses.forEach { clause ->
        if (clause.tokens.isEmpty()) return@forEach
        current += clause
        if (clause.plainText.contains(PARAGRAPH_BREAK)) {
            grouped += current
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) grouped += current

    return grouped.mapIndexed { pIndex, paragraphClauses ->
        val builder = StringBuilder()
        val positionedTokens = mutableListOf<PositionedToken>()
        val positionedClauses = mutableListOf<PositionedClause>()
        var hasStreaming = false
        paragraphClauses.forEach { clause ->
            if (clause.phase == TranscriptTokenPhase.STREAMING) hasStreaming = true
            val clauseStart = if (builder.isNotEmpty()) builder.length + 1 else 0
            clause.tokens.forEach { token ->
                if (builder.isNotEmpty()) builder.append(' ')
                val start = builder.length
                builder.append(token.text)
                positionedTokens += PositionedToken(token, start, builder.length, token.firstSeenEpochMs)
            }
            if (builder.length > clauseStart) {
                positionedClauses +=
                    PositionedClause(
                        clauseId = clause.clauseId,
                        phase = clause.phase,
                        startChar = clauseStart,
                        endChar = builder.length,
                        phaseChangedMs = clause.phaseChangedEpochMs,
                        wasRefined = clause.wasRefined,
                    )
            }
        }
        TranscriptParagraphModel(builder.toString(), positionedTokens, positionedClauses, pIndex == grouped.lastIndex, hasStreaming)
    }
}

internal fun resolveLatestEventMs(paragraphs: List<TranscriptParagraphModel>): Long {
    val tokenMax = paragraphs.flatMap { it.tokens }.maxOfOrNull { it.localStartMs } ?: 0L
    val clauseMax = paragraphs.flatMap { it.clauses }.maxOfOrNull { it.phaseChangedMs } ?: 0L
    return maxOf(tokenMax, clauseMax)
}

internal fun hasTransientAnimation(paragraphs: List<TranscriptParagraphModel>): Boolean =
    paragraphs.any { paragraph ->
        paragraph.tokens.any { it.token.phase == TranscriptTokenPhase.STREAMING || it.token.revisedFromText != null } ||
            paragraph.clauses.any { it.wasRefined && it.phaseChangedMs > 0L }
    }

internal fun tokenLineRects(
    layoutResult: TextLayoutResult,
    startChar: Int,
    endChar: Int,
): List<Rect> {
    val textLength = layoutResult.layoutInput.text.length
    val safeStart = startChar.coerceIn(0, textLength)
    val safeEnd = endChar.coerceIn(safeStart, textLength)
    if (safeStart >= safeEnd) return emptyList()

    val rectsByLine = mutableMapOf<Int, Rect>()
    for (index in safeStart until safeEnd) {
        val line = layoutResult.getLineForOffset(index)
        val lineTop = layoutResult.getLineTop(line)
        val lineBottom = layoutResult.getLineBottom(line)
        val box = layoutResult.getBoundingBox(index)
        val existing = rectsByLine[line]
        rectsByLine[line] =
            if (existing == null) {
                Rect(box.left, lineTop, box.right, lineBottom)
            } else {
                Rect(minOf(existing.left, box.left), lineTop, maxOf(existing.right, box.right), lineBottom)
            }
    }
    return rectsByLine.values.toList()
}

private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
private val WHITESPACE = Regex("\\s+")
