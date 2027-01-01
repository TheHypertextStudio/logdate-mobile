package app.logdate.feature.editor.ui.audio

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import kotlin.math.PI
import kotlin.math.sin

internal data class TranscriptPalette(
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color,
)

internal data class PillMetrics(
    val horizontalPaddingPx: Float,
    val verticalInsetPx: Float,
    val centerYOffsetPx: Float,
    val cornerRadiusPx: Float,
    val minHeightPx: Float,
)

internal fun DrawScope.drawEnhancingBackgrounds(
    layoutResult: TextLayoutResult,
    paragraph: TranscriptParagraphModel,
    palette: TranscriptPalette,
    metrics: PillMetrics,
    shimmerPhase: Float,
    reduceMotion: Boolean,
    nowMs: Long,
) {
    val coveredClauseIds = mutableSetOf<Long>()
    paragraph.clauses.forEach { clause ->
        when (clause.phase) {
            TranscriptTokenPhase.REFINING -> {
                coveredClauseIds += clause.clauseId
                drawRefiningClausePill(layoutResult, clause, palette, metrics, shimmerPhase, reduceMotion, nowMs)
            }

            TranscriptTokenPhase.SETTLED -> {
                val ageMs = (nowMs - clause.phaseChangedMs).toFloat()
                if (clause.wasRefined && clause.phaseChangedMs > 0L && ageMs in 0f..LiveTranscriptTokens.ENHANCE_SETTLE_MS) {
                    coveredClauseIds += clause.clauseId
                    drawSettlingPillRects(
                        rects = tokenLineRects(layoutResult, clause.startChar, clause.endChar),
                        palette = palette,
                        metrics = metrics,
                        ageMs = ageMs,
                        reduceMotion = reduceMotion,
                    )
                }
            }

            TranscriptTokenPhase.STREAMING -> {}
        }
    }

    drawMergedRevisedTokenPills(layoutResult, paragraph, coveredClauseIds, palette, metrics, reduceMotion, nowMs)
}

private fun DrawScope.drawRefiningClausePill(
    layoutResult: TextLayoutResult,
    clause: PositionedClause,
    palette: TranscriptPalette,
    metrics: PillMetrics,
    shimmerPhase: Float,
    reduceMotion: Boolean,
    nowMs: Long,
) {
    val hasTimestamp = clause.phaseChangedMs > 0L
    val ageMs =
        if (hasTimestamp) {
            (nowMs - clause.phaseChangedMs).coerceAtLeast(0L).toFloat()
        } else {
            LiveTranscriptTokens.ENHANCE_ENTER_FADE_MS
        }
    val animateEntrance = !reduceMotion && hasTimestamp
    val enterScale =
        if (animateEntrance) {
            LiveTranscriptTokens.REFINING_PILL_MIN_SCALE +
                LiveTranscriptTokens.REFINING_PILL_SCALE_SPAN * LiveTranscriptTokens.ClauseEntranceSpring.evaluate(ageMs)
        } else {
            1f
        }
    val enterAlpha =
        if (animateEntrance) {
            easeOutCubic((ageMs / LiveTranscriptTokens.ENHANCE_ENTER_FADE_MS).coerceIn(0f, 1f))
        } else {
            1f
        }
    val shimmerPos = shimmerPhase * LiveTranscriptTokens.SHIMMER_SWEEP_RANGE + LiveTranscriptTokens.SHIMMER_SWEEP_ORIGIN

    tokenLineRects(layoutResult, clause.startChar, clause.endChar).forEach { rect ->
        val width = (rect.width + metrics.horizontalPaddingPx * 2f) * enterScale
        val rawHeight = (rect.height - metrics.verticalInsetPx * 2f).coerceAtLeast(metrics.minHeightPx)
        val height =
            rawHeight * (
                LiveTranscriptTokens.REFINING_PILL_MIN_HEIGHT_RATIO +
                    LiveTranscriptTokens.REFINING_PILL_HEIGHT_RATIO_SPAN * enterScale
            )
        val pillLeft = (rect.left + rect.right) / 2f - width / 2f
        val pillTop = (rect.top + rect.bottom) / 2f + metrics.centerYOffsetPx - height / 2f
        val corner = CornerRadius(metrics.cornerRadiusPx, metrics.cornerRadiusPx)
        val path = Path().apply { addRoundRect(RoundRect(pillLeft, pillTop, pillLeft + width, pillTop + height, corner)) }

        drawPath(path = path, color = palette.tertiaryContainer.copy(alpha = LiveTranscriptTokens.REFINING_PILL_ALPHA * enterAlpha))
        if (!reduceMotion) {
            val sx0 = pillLeft + width * (shimmerPos - LiveTranscriptTokens.SHIMMER_BAND_HALF_WIDTH)
            val sx1 = pillLeft + width * (shimmerPos + LiveTranscriptTokens.SHIMMER_BAND_HALF_WIDTH)
            clipPath(path) {
                drawRect(
                    brush =
                        Brush.linearGradient(
                            colors =
                                listOf(
                                    palette.primaryContainer.copy(alpha = 0f),
                                    palette.primaryContainer.copy(alpha = LiveTranscriptTokens.SHIMMER_BAND_ALPHA * enterAlpha),
                                    palette.primaryContainer.copy(alpha = 0f),
                                ),
                            start = Offset(sx0, pillTop),
                            end = Offset(sx1, pillTop + height),
                        ),
                    topLeft = Offset(pillLeft, pillTop),
                    size = Size(width, height),
                )
            }
        }
    }
}

private fun DrawScope.drawSettlingPillRects(
    rects: List<Rect>,
    palette: TranscriptPalette,
    metrics: PillMetrics,
    ageMs: Float,
    reduceMotion: Boolean,
) {
    val fadeProgress = (ageMs / LiveTranscriptTokens.ENHANCE_SETTLE_MS).coerceIn(0f, 1f)
    val popScale =
        if (reduceMotion) {
            1f
        } else {
            val popPhase = (ageMs / LiveTranscriptTokens.ENHANCE_POP_MS).coerceIn(0f, 1f)
            1f + LiveTranscriptTokens.SETTLING_PILL_POP_AMPLITUDE * sin(popPhase * PI.toFloat())
        }
    val alpha = (1f - easeOutCubic(fadeProgress)) * LiveTranscriptTokens.SETTLING_PILL_MAX_ALPHA
    val tintProgress = easeOutCubic((fadeProgress * LiveTranscriptTokens.SETTLING_TINT_RAMP_MULTIPLIER).coerceIn(0f, 1f))
    val color = lerp(palette.tertiaryContainer, palette.primaryContainer, tintProgress)

    rects.forEach { rect ->
        val width = (rect.width + metrics.horizontalPaddingPx * 2f) * popScale
        val height = (rect.height - metrics.verticalInsetPx * 2f).coerceAtLeast(metrics.minHeightPx) * popScale
        val centerX = (rect.left + rect.right) / 2f
        val centerY = (rect.top + rect.bottom) / 2f + metrics.centerYOffsetPx
        drawRoundRect(
            color = color.copy(alpha = alpha),
            topLeft = Offset(centerX - width / 2f, centerY - height / 2f),
            size = Size(width, height),
            cornerRadius = CornerRadius(metrics.cornerRadiusPx, metrics.cornerRadiusPx),
        )
    }
}

private fun DrawScope.drawMergedRevisedTokenPills(
    layoutResult: TextLayoutResult,
    paragraph: TranscriptParagraphModel,
    coveredClauseIds: Set<Long>,
    palette: TranscriptPalette,
    metrics: PillMetrics,
    reduceMotion: Boolean,
    nowMs: Long,
) {
    val uncovered =
        paragraph.tokens.filter { positioned ->
            // This runs every frame, and hardly any word is a fresh revision, so check that first.
            val ageMs = (nowMs - positioned.localStartMs).toFloat()
            val isFreshRevision = positioned.token.revisedFromText != null && ageMs in 0f..LiveTranscriptTokens.ENHANCE_SETTLE_MS
            if (!isFreshRevision) return@filter false
            val clause = paragraph.clauses.firstOrNull { positioned.startChar >= it.startChar && positioned.endChar <= it.endChar }
            clause == null || clause.clauseId !in coveredClauseIds
        }
    if (uncovered.isEmpty()) return

    val lineBuckets = mutableMapOf<Int, MutableList<Pair<Rect, Float>>>()
    uncovered.forEach { positioned ->
        val ageMs = (nowMs - positioned.localStartMs).toFloat()
        tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
            val line = layoutResult.getLineForVerticalPosition((rect.top + rect.bottom) / 2f)
            lineBuckets.getOrPut(line) { mutableListOf() } += rect to ageMs
        }
    }

    val maxGapPx = metrics.horizontalPaddingPx * LiveTranscriptTokens.REVISED_MERGE_MAX_GAP_MULTIPLIER
    lineBuckets.values.forEach { entries ->
        val sorted = entries.sortedBy { it.first.left }
        var groupRect = sorted.first().first
        var groupAge = sorted.first().second
        for (i in 1 until sorted.size) {
            val (nextRect, nextAge) = sorted[i]
            if (nextRect.left - groupRect.right <= maxGapPx) {
                groupRect =
                    Rect(
                        left = minOf(groupRect.left, nextRect.left),
                        top = minOf(groupRect.top, nextRect.top),
                        right = maxOf(groupRect.right, nextRect.right),
                        bottom = maxOf(groupRect.bottom, nextRect.bottom),
                    )
                groupAge = minOf(groupAge, nextAge)
            } else {
                drawSettlingPillRects(listOf(groupRect), palette, metrics, groupAge, reduceMotion)
                groupRect = nextRect
                groupAge = nextAge
            }
        }
        drawSettlingPillRects(listOf(groupRect), palette, metrics, groupAge, reduceMotion)
    }
}
