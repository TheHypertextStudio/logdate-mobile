package app.logdate.feature.editor.ui.audio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase

/** Neighbouring words at rest that share a color, from [startChar] up to but not including [endChar]. */
internal data class RestingRun(
    val startChar: Int,
    val endChar: Int,
    val isTentative: Boolean,
)

private fun PositionedToken.ageMs(nowMs: Long): Float = (nowMs - localStartMs).coerceAtLeast(0L).toFloat()

private fun PositionedToken.isEntering(nowMs: Long): Boolean =
    token.phase == TranscriptTokenPhase.STREAMING && ageMs(nowMs) < LiveTranscriptTokens.STREAM_ENTER_WINDOW_MS

private fun PositionedToken.isRevised(nowMs: Long): Boolean =
    token.revisedFromText != null && ageMs(nowMs) < LiveTranscriptTokens.REVISED_TEXT_WINDOW_MS

private fun PositionedToken.isTentative(isRecording: Boolean): Boolean = isRecording && token.phase == TranscriptTokenPhase.STREAMING

private fun TranscriptPalette.textColor(isTentative: Boolean): Color = if (isTentative) onSurfaceVariant else onSurface

/** The positions in [tokens] of the words that are still appearing or changing at [nowMs]. */
internal fun movingTokenIndices(
    tokens: List<PositionedToken>,
    nowMs: Long,
): List<Int> = tokens.indices.filter { tokens[it].isEntering(nowMs) || tokens[it].isRevised(nowMs) }

/**
 * Joins the words that aren't [moving] into runs of one color. A recording is mostly one run, however
 * long it gets, so drawing it costs the same as drawing its text once.
 */
internal fun restingRuns(
    tokens: List<PositionedToken>,
    moving: List<Int>,
    isRecording: Boolean,
): List<RestingRun> {
    val skipped = moving.toSet()
    val runs = mutableListOf<RestingRun>()
    var open: RestingRun? = null
    tokens.forEachIndexed { index, positioned ->
        val tentative = positioned.isTentative(isRecording)
        val current = open
        open =
            when {
                index in skipped -> {
                    current?.let(runs::add)
                    null
                }

                current != null && current.isTentative == tentative -> {
                    current.copy(endChar = positioned.endChar)
                }

                else -> {
                    current?.let(runs::add)
                    RestingRun(positioned.startChar, positioned.endChar, tentative)
                }
            }
    }
    open?.let(runs::add)
    return runs
}

/**
 * The areas that characters [startChar] until [endChar] cover. Whole lines in the middle share one
 * area, and only the first and last lines are measured character by character.
 */
internal fun runRects(
    layoutResult: TextLayoutResult,
    startChar: Int,
    endChar: Int,
): List<Rect> {
    val textLength = layoutResult.layoutInput.text.length
    val start = startChar.coerceIn(0, textLength)
    val end = endChar.coerceIn(start, textLength)
    if (start >= end) return emptyList()
    val firstLine = layoutResult.getLineForOffset(start)
    val lastLine = layoutResult.getLineForOffset(end - 1)
    if (firstLine == lastLine) return lineRects(layoutResult, firstLine, start, end)
    return buildList {
        addAll(lineRects(layoutResult, firstLine, start, layoutResult.getLineEnd(firstLine)))
        if (lastLine - firstLine > 1) {
            add(
                Rect(
                    left = 0f,
                    top = layoutResult.getLineTop(firstLine + 1),
                    right = layoutResult.size.width.toFloat(),
                    bottom = layoutResult.getLineBottom(lastLine - 1),
                ),
            )
        }
        addAll(lineRects(layoutResult, lastLine, layoutResult.getLineStart(lastLine), end))
    }
}

/** Areas on one line. Text that mixes writing directions can leave gaps, so neighbours join only where they touch. */
private fun lineRects(
    layoutResult: TextLayoutResult,
    line: Int,
    startChar: Int,
    endChar: Int,
): List<Rect> {
    val top = layoutResult.getLineTop(line)
    val bottom = layoutResult.getLineBottom(line)
    val rects = mutableListOf<Rect>()
    for (index in startChar until endChar) {
        val box = layoutResult.getBoundingBox(index)
        val previous = rects.lastOrNull()
        if (previous != null && box.left <= previous.right + TOUCHING_PX && box.right >= previous.left - TOUCHING_PX) {
            rects[rects.lastIndex] = Rect(minOf(previous.left, box.left), top, maxOf(previous.right, box.right), bottom)
        } else {
            rects += Rect(box.left, top, box.right, bottom)
        }
    }
    return rects
}

internal fun DrawScope.drawRestingRuns(
    layoutResult: TextLayoutResult,
    runs: List<RestingRun>,
    palette: TranscriptPalette,
) {
    runs.forEach { run ->
        drawTextWithin(layoutResult, runRects(layoutResult, run.startChar, run.endChar), palette.textColor(run.isTentative))
    }
}

internal fun DrawScope.drawMovingTokens(
    layoutResult: TextLayoutResult,
    tokens: List<PositionedToken>,
    palette: TranscriptPalette,
    reduceMotion: Boolean,
    nowMs: Long,
    riseMaxPx: Float,
    isRecording: Boolean,
) {
    tokens.forEach { positioned ->
        val color = palette.textColor(positioned.isTentative(isRecording))
        val ageMs = positioned.ageMs(nowMs)
        when {
            reduceMotion -> drawReducedMotionToken(layoutResult, positioned, color, ageMs)
            positioned.isEntering(nowMs) -> drawSpringGraphemeToken(layoutResult, positioned, palette.primary, color, ageMs, riseMaxPx)
            else -> drawSettledRevisedToken(layoutResult, positioned, color, ageMs)
        }
    }
}

private fun DrawScope.drawReducedMotionToken(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
    ageMs: Float,
) {
    val progress = (ageMs / LiveTranscriptTokens.REDUCED_MOTION_FADE_MS).coerceIn(0f, 1f)
    val alpha = LiveTranscriptTokens.REDUCED_MOTION_MIN_ALPHA + LiveTranscriptTokens.REDUCED_MOTION_ALPHA_SPAN * progress
    drawTextWithin(layoutResult, tokenLineRects(layoutResult, positioned.startChar, positioned.endChar), color.copy(alpha = alpha))
}

private fun DrawScope.drawSpringGraphemeToken(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    enteringAccent: Color,
    settledColor: Color,
    ageMs: Float,
    riseMaxPx: Float,
) {
    val start = positioned.startChar.coerceIn(0, layoutResult.layoutInput.text.length)
    val end = positioned.endChar.coerceIn(start, layoutResult.layoutInput.text.length)
    for (index in start until end) {
        val staggerSlot = (index - start).coerceAtMost(LiveTranscriptTokens.MAX_STAGGER_GLYPH_INDEX)
        val localAge = (ageMs - staggerSlot * LiveTranscriptTokens.GRAPHEME_STAGGER_MS).coerceAtLeast(0f)
        val springVal = LiveTranscriptTokens.GlyphSettleSpring.evaluate(localAge)
        val fade = easeOutCubic((localAge / LiveTranscriptTokens.STREAM_FADE_MS).coerceIn(0f, 1f))
        val offsetY = (1f - springVal) * riseMaxPx
        val glyphScale = LiveTranscriptTokens.ENTERING_GLYPH_MIN_SCALE + LiveTranscriptTokens.ENTERING_GLYPH_SCALE_SPAN * springVal
        val line = layoutResult.getLineForOffset(index)
        val lineTop = layoutResult.getLineTop(line)
        val lineBottom = layoutResult.getLineBottom(line)
        val box = layoutResult.getBoundingBox(index)
        val tintProgress = (localAge / LiveTranscriptTokens.STREAM_TINT_BLEND_MS).coerceIn(0f, 1f)
        val tint = if (tintProgress < 1f) lerp(enteringAccent, settledColor, tintProgress) else settledColor
        val alpha = LiveTranscriptTokens.ENTERING_GLYPH_MIN_ALPHA + LiveTranscriptTokens.ENTERING_GLYPH_ALPHA_SPAN * fade

        scale(scaleX = glyphScale, scaleY = glyphScale, pivot = Offset(box.center.x, box.center.y + offsetY)) {
            translate(top = offsetY) {
                clipRect(left = box.left, top = lineTop, right = box.right, bottom = lineBottom) {
                    drawText(layoutResult, color = tint.copy(alpha = alpha))
                }
            }
        }
    }
}

private fun DrawScope.drawSettledRevisedToken(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
    ageMs: Float,
) {
    val springVal = LiveTranscriptTokens.GlyphSettleSpring.evaluate(ageMs)
    val scaleFactor = LiveTranscriptTokens.REVISED_GLYPH_MIN_SCALE + LiveTranscriptTokens.REVISED_GLYPH_SCALE_SPAN * springVal
    val fade = easeOutCubic((ageMs / LiveTranscriptTokens.REVISED_FADE_MS).coerceIn(0f, 1f))
    val alpha = LiveTranscriptTokens.REVISED_GLYPH_MIN_ALPHA + LiveTranscriptTokens.REVISED_GLYPH_ALPHA_SPAN * fade
    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
        scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = rect.center) {
            clipRect(left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom) {
                drawText(layoutResult, color = color.copy(alpha = alpha))
            }
        }
    }
}

private fun DrawScope.drawTextWithin(
    layoutResult: TextLayoutResult,
    rects: List<Rect>,
    color: Color,
) {
    rects.forEach { rect ->
        clipRect(left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom) {
            drawText(layoutResult, color = color)
        }
    }
}

private const val TOUCHING_PX = 0.5f
