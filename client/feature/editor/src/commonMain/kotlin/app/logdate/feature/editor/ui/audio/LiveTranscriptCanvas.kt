@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.transcription.LiveTranscriptClause
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.LiveTranscriptToken
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val GRAPHEME_STAGGER_MS = 12L
private const val STREAM_ENTER_WINDOW_MS = 300f
private const val STREAM_FADE_MS = 160f
private const val DIFF_TEXT_SPRING_MS = 280f
private const val ENHANCE_ENTER_FADE_MS = 220f
private const val ENHANCE_SETTLE_MS = 550f
private const val ENHANCE_POP_MS = 240f
private const val SHIMMER_CYCLE_MS = 1_200L
private const val REDUCED_MOTION_FADE_MS = 120f
private const val MAX_ANIMATION_WINDOW_MS = 580L
private const val SPRING_ZETA = 0.58f
private const val SPRING_OMEGA = 19.0f
private const val GLYPH_SPRING_ZETA = 0.88f
private const val GLYPH_SPRING_OMEGA = 22.0f

private data class PositionedToken(
    val token: LiveTranscriptToken,
    val startChar: Int,
    val endChar: Int,
    val localStartMs: Long,
)

private data class PositionedClause(
    val clauseId: Long,
    val phase: TranscriptTokenPhase,
    val startChar: Int,
    val endChar: Int,
    val phaseChangedMs: Long,
    val wasRefined: Boolean,
)

private data class TranscriptParagraphModel(
    val text: String,
    val tokens: List<PositionedToken>,
    val clauses: List<PositionedClause>,
    val isLatest: Boolean,
    val hasActiveStreaming: Boolean,
)

private data class TranscriptPalette(
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color,
)

/**
 * Renders live transcription paragraphs in a single text-layout pass per
 * paragraph so kerning, ligatures, line wraps, and RTL shaping never jump
 * while incoming glyphs land on an expressive spring or enhancing clauses
 * shimmer behind unified rounded contours.
 */
@Composable
internal fun LiveTranscriptCanvas(
    text: String,
    liveFrame: LiveTranscriptFrame?,
    isRefining: Boolean,
    audioLevels: List<Float>,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
    clockMsOverride: Long? = null,
) {
    val systemReduceMotion by rememberSystemReduceMotion()
    val reduceMotion = reduceMotionOverride ?: systemReduceMotion
    val paragraphs = remember(text, liveFrame, isRefining) { buildParagraphModels(text, liveFrame, isRefining) }
    val latestEventMs = remember(paragraphs) { resolveLatestEventMs(paragraphs) }
    val animationClockMs = rememberTranscriptClockMs(paragraphs, latestEventMs, clockMsOverride)
    val shimmerPhase = rememberShimmerPhase(paragraphs, reduceMotion, clockMsOverride)

    val textStyle =
        MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Normal,
            lineHeight = MaterialTheme.typography.headlineMedium.lineHeight * 1.22f,
            textDirection = TextDirection.Content,
        )
    val palette =
        TranscriptPalette(
            onSurface = MaterialTheme.colorScheme.onSurface,
            onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant,
            primary = MaterialTheme.colorScheme.primary,
            primaryContainer = MaterialTheme.colorScheme.primaryContainer,
            tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer,
        )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        paragraphs.forEach { paragraph ->
            LiveTranscriptParagraph(
                paragraph = paragraph,
                textStyle = textStyle,
                palette = palette,
                shimmerPhase = shimmerPhase,
                reduceMotion = reduceMotion,
                nowMs = clockMsOverride ?: animationClockMs,
                isRecording = isRecording && audioLevels.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun rememberTranscriptClockMs(
    paragraphs: List<TranscriptParagraphModel>,
    latestEventMs: Long,
    clockMsOverride: Long?,
): Long {
    val clockOriginMs = remember { mutableLongStateOf(0L) }
    val animationClockMs =
        remember(latestEventMs, clockMsOverride) {
            mutableLongStateOf(clockMsOverride ?: latestEventMs + MAX_ANIMATION_WINDOW_MS)
        }

    LaunchedEffect(latestEventMs, clockMsOverride) {
        if (clockMsOverride != null) {
            animationClockMs.longValue = clockMsOverride
            return@LaunchedEffect
        }
        if (!hasTransientAnimation(paragraphs) || latestEventMs <= 0L) {
            animationClockMs.longValue = latestEventMs + MAX_ANIMATION_WINDOW_MS
            return@LaunchedEffect
        }
        val startFrameNanos = withFrameNanos { it }
        clockOriginMs.longValue = startFrameNanos / 1_000_000L
        while (true) {
            val frameNanos = withFrameNanos { it }
            val elapsed = (frameNanos / 1_000_000L - clockOriginMs.longValue).coerceAtLeast(0L)
            animationClockMs.longValue = latestEventMs + elapsed
            if (elapsed >= MAX_ANIMATION_WINDOW_MS) break
        }
    }
    return animationClockMs.longValue
}

@Composable
private fun rememberShimmerPhase(
    paragraphs: List<TranscriptParagraphModel>,
    reduceMotion: Boolean,
    clockMsOverride: Long?,
): Float {
    if (clockMsOverride != null) {
        return (((clockMsOverride % SHIMMER_CYCLE_MS) + SHIMMER_CYCLE_MS) % SHIMMER_CYCLE_MS) / SHIMMER_CYCLE_MS.toFloat()
    }
    val hasRefining = paragraphs.any { paragraph -> paragraph.clauses.any { it.phase == TranscriptTokenPhase.REFINING } }
    if (!hasRefining || reduceMotion) return 0.5f
    val infiniteTransition = rememberInfiniteTransition(label = "enhancing_clause_shimmer")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = SHIMMER_CYCLE_MS.toInt(), easing = LinearEasing)),
        label = "Enhancing shimmer sweep",
    )
    return phase
}

@Composable
private fun LiveTranscriptParagraph(
    paragraph: TranscriptParagraphModel,
    textStyle: TextStyle,
    palette: TranscriptPalette,
    shimmerPhase: Float,
    reduceMotion: Boolean,
    nowMs: Long,
    isRecording: Boolean,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseColor = if (paragraph.hasActiveStreaming) palette.onSurfaceVariant else palette.onSurface
    val horizontalInsetPx = with(density) { 8.dp.toPx() }
    val riseMaxPx = with(density) { 1.5.dp.toPx() }
    val pillPadXPx = with(density) { 5.5.dp.toPx() }
    val pillInsetYPx = with(density) { 2.dp.toPx() }
    val pillCenterYOffsetPx = with(density) { 1.dp.toPx() }
    val pillRadiusPx = with(density) { 11.dp.toPx() }

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    this.text = AnnotatedString(paragraph.text)
                },
    ) {
        val textMaxWidthPx = with(density) { (maxWidth - 16.dp).roundToPx().coerceAtLeast(1) }
        val layoutResult =
            remember(paragraph.text, textStyle, textMaxWidthPx, baseColor) {
                textMeasurer.measure(
                    text = AnnotatedString(paragraph.text),
                    style = textStyle.copy(color = baseColor),
                    constraints = Constraints(maxWidth = textMaxWidthPx),
                )
            }
        val heightDp =
            with(density) {
                layoutResult.size.height
                    .toDp()
                    .coerceAtLeast(28.dp)
            }

        Canvas(modifier = Modifier.fillMaxWidth().height(heightDp)) {
            translate(left = horizontalInsetPx) {
                drawEnhancingBackgrounds(
                    layoutResult = layoutResult,
                    paragraph = paragraph,
                    palette = palette,
                    shimmerPhase = shimmerPhase,
                    reduceMotion = reduceMotion,
                    nowMs = nowMs,
                    pillPadXPx = pillPadXPx,
                    pillInsetYPx = pillInsetYPx,
                    pillCenterYOffsetPx = pillCenterYOffsetPx,
                    pillRadiusPx = pillRadiusPx,
                )
                drawParagraphTokens(
                    layoutResult = layoutResult,
                    paragraph = paragraph,
                    palette = palette,
                    reduceMotion = reduceMotion,
                    nowMs = nowMs,
                    riseMaxPx = riseMaxPx,
                    baseColor = baseColor,
                    isRecording = isRecording,
                )
            }
        }
    }
}

private fun DrawScope.drawEnhancingBackgrounds(
    layoutResult: TextLayoutResult,
    paragraph: TranscriptParagraphModel,
    palette: TranscriptPalette,
    shimmerPhase: Float,
    reduceMotion: Boolean,
    nowMs: Long,
    pillPadXPx: Float,
    pillInsetYPx: Float,
    pillCenterYOffsetPx: Float,
    pillRadiusPx: Float,
) {
    val coveredClauseIds = mutableSetOf<Long>()
    paragraph.clauses.forEach { clause ->
        when (clause.phase) {
            TranscriptTokenPhase.REFINING -> {
                coveredClauseIds += clause.clauseId
                drawRefiningClausePill(
                    layoutResult = layoutResult,
                    clause = clause,
                    palette = palette,
                    shimmerPhase = shimmerPhase,
                    reduceMotion = reduceMotion,
                    nowMs = nowMs,
                    pillPadXPx = pillPadXPx,
                    pillInsetYPx = pillInsetYPx,
                    pillCenterYOffsetPx = pillCenterYOffsetPx,
                    pillRadiusPx = pillRadiusPx,
                )
            }

            TranscriptTokenPhase.SETTLED -> {
                if (clause.wasRefined && clause.phaseChangedMs > 0L) {
                    val ageMs = (nowMs - clause.phaseChangedMs).toFloat()
                    if (ageMs in 0f..ENHANCE_SETTLE_MS) {
                        coveredClauseIds += clause.clauseId
                        drawSettlingPillRects(
                            rects = tokenLineRects(layoutResult, clause.startChar, clause.endChar),
                            palette = palette,
                            ageMs = ageMs,
                            reduceMotion = reduceMotion,
                            pillPadXPx = pillPadXPx,
                            pillInsetYPx = pillInsetYPx,
                            pillCenterYOffsetPx = pillCenterYOffsetPx,
                            pillRadiusPx = pillRadiusPx,
                        )
                    }
                }
            }

            TranscriptTokenPhase.STREAMING -> {}
        }
    }

    drawMergedRevisedTokenPills(
        layoutResult = layoutResult,
        tokens = paragraph.tokens,
        coveredClauseIds = coveredClauseIds,
        clauses = paragraph.clauses,
        palette = palette,
        reduceMotion = reduceMotion,
        nowMs = nowMs,
        pillPadXPx = pillPadXPx,
        pillInsetYPx = pillInsetYPx,
        pillCenterYOffsetPx = pillCenterYOffsetPx,
        pillRadiusPx = pillRadiusPx,
    )
}

private fun DrawScope.drawRefiningClausePill(
    layoutResult: TextLayoutResult,
    clause: PositionedClause,
    palette: TranscriptPalette,
    shimmerPhase: Float,
    reduceMotion: Boolean,
    nowMs: Long,
    pillPadXPx: Float,
    pillInsetYPx: Float,
    pillCenterYOffsetPx: Float,
    pillRadiusPx: Float,
) {
    val ageMs = if (clause.phaseChangedMs > 0L) (nowMs - clause.phaseChangedMs).coerceAtLeast(0L).toFloat() else ENHANCE_ENTER_FADE_MS
    val enterScale = if (reduceMotion || clause.phaseChangedMs == 0L) 1f else 0.96f + 0.04f * expressiveSpatialSpring(ageMs, 0.75f)
    val enterAlpha = if (reduceMotion || clause.phaseChangedMs == 0L) 1f else easeOutCubic((ageMs / ENHANCE_ENTER_FADE_MS).coerceIn(0f, 1f))
    val shimmerPos = shimmerPhase * 1.6f - 0.3f

    tokenLineRects(layoutResult, clause.startChar, clause.endChar).forEach { rect ->
        val rawWidth = rect.width + pillPadXPx * 2f
        val rawHeight = (rect.height - pillInsetYPx * 2f).coerceAtLeast(8f)
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f + pillCenterYOffsetPx
        val width = rawWidth * enterScale
        val height = rawHeight * (0.94f + 0.06f * enterScale)
        val pillLeft = cx - width / 2f
        val pillTop = cy - height / 2f
        val roundRect =
            RoundRect(pillLeft, pillTop, pillLeft + width, pillTop + height, CornerRadius(pillRadiusPx, pillRadiusPx))
        val path = Path().apply { addRoundRect(roundRect) }

        drawPath(path = path, color = palette.tertiaryContainer.copy(alpha = 0.90f * enterAlpha))
        if (!reduceMotion) {
            val sx0 = pillLeft + width * (shimmerPos - 0.38f)
            val sx1 = pillLeft + width * (shimmerPos + 0.38f)
            clipPath(path) {
                drawRect(
                    brush =
                        Brush.linearGradient(
                            colors =
                                listOf(
                                    palette.primaryContainer.copy(alpha = 0f),
                                    palette.primaryContainer.copy(alpha = 0.88f * enterAlpha),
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
    ageMs: Float,
    reduceMotion: Boolean,
    pillPadXPx: Float,
    pillInsetYPx: Float,
    pillCenterYOffsetPx: Float,
    pillRadiusPx: Float,
) {
    val fadeP = (ageMs / ENHANCE_SETTLE_MS).coerceIn(0f, 1f)
    val popScale = if (reduceMotion) 1f else 1f + 0.042f * sin((ageMs / ENHANCE_POP_MS).coerceIn(0f, 1f) * PI.toFloat())
    val alpha = (1f - easeOutCubic(fadeP)) * 0.86f
    val color = lerp(palette.tertiaryContainer, palette.primaryContainer, easeOutCubic((fadeP * 1.4f).coerceIn(0f, 1f)))

    rects.forEach { rect ->
        val width = (rect.width + pillPadXPx * 2f) * popScale
        val height = ((rect.height - pillInsetYPx * 2f).coerceAtLeast(8f)) * popScale
        val cx = (rect.left + rect.right) / 2f
        val cy = (rect.top + rect.bottom) / 2f + pillCenterYOffsetPx
        drawRoundRect(
            color = color.copy(alpha = alpha),
            topLeft = Offset(cx - width / 2f, cy - height / 2f),
            size = Size(width, height),
            cornerRadius = CornerRadius(pillRadiusPx, pillRadiusPx),
        )
    }
}

private fun DrawScope.drawMergedRevisedTokenPills(
    layoutResult: TextLayoutResult,
    tokens: List<PositionedToken>,
    coveredClauseIds: Set<Long>,
    clauses: List<PositionedClause>,
    palette: TranscriptPalette,
    reduceMotion: Boolean,
    nowMs: Long,
    pillPadXPx: Float,
    pillInsetYPx: Float,
    pillCenterYOffsetPx: Float,
    pillRadiusPx: Float,
) {
    val uncoveredRevised =
        tokens.filter { positioned ->
            val clause = clauses.firstOrNull { positioned.startChar >= it.startChar && positioned.endChar <= it.endChar }
            val covered = clause != null && clause.clauseId in coveredClauseIds
            val ageMs = (nowMs - positioned.localStartMs).toFloat()
            !covered && positioned.token.revisedFromText != null && ageMs in 0f..ENHANCE_SETTLE_MS
        }
    if (uncoveredRevised.isEmpty()) return

    val lineBuckets = mutableMapOf<Int, MutableList<Pair<Rect, Float>>>()
    uncoveredRevised.forEach { positioned ->
        val ageMs = (nowMs - positioned.localStartMs).toFloat()
        tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
            val line = layoutResult.getLineForVerticalPosition((rect.top + rect.bottom) / 2f)
            lineBuckets.getOrPut(line) { mutableListOf() } += rect to ageMs
        }
    }

    val maxGapPx = pillPadXPx * 3.5f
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
                drawSettlingPillRects(
                    listOf(groupRect),
                    palette,
                    groupAge,
                    reduceMotion,
                    pillPadXPx,
                    pillInsetYPx,
                    pillCenterYOffsetPx,
                    pillRadiusPx,
                )
                groupRect = nextRect
                groupAge = nextAge
            }
        }
        drawSettlingPillRects(
            listOf(groupRect),
            palette,
            groupAge,
            reduceMotion,
            pillPadXPx,
            pillInsetYPx,
            pillCenterYOffsetPx,
            pillRadiusPx,
        )
    }
}

private fun DrawScope.drawParagraphTokens(
    layoutResult: TextLayoutResult,
    paragraph: TranscriptParagraphModel,
    palette: TranscriptPalette,
    reduceMotion: Boolean,
    nowMs: Long,
    riseMaxPx: Float,
    baseColor: Color,
    isRecording: Boolean,
) {
    if (paragraph.tokens.isEmpty()) {
        drawText(layoutResult, color = baseColor)
        return
    }
    paragraph.tokens.forEach { positioned ->
        val token = positioned.token
        val ageMs = (nowMs - positioned.localStartMs).coerceAtLeast(0L).toFloat()
        val isEntering = token.phase == TranscriptTokenPhase.STREAMING && ageMs < STREAM_ENTER_WINDOW_MS
        val isRevised = token.revisedFromText != null && ageMs < DIFF_TEXT_SPRING_MS
        val targetColor =
            when (token.phase) {
                TranscriptTokenPhase.STREAMING -> if (isRecording) palette.onSurfaceVariant else palette.onSurface
                TranscriptTokenPhase.REFINING -> palette.onSurface
                TranscriptTokenPhase.SETTLED -> palette.onSurface
            }

        when {
            reduceMotion -> drawReducedMotionToken(layoutResult, positioned, targetColor, ageMs, isEntering || isRevised)
            isEntering -> drawSpringGraphemeToken(layoutResult, positioned, palette.primary, targetColor, ageMs, riseMaxPx)
            isRevised -> drawSettledRevisedToken(layoutResult, positioned, targetColor, ageMs)
            else -> drawTokenSlice(layoutResult, positioned, targetColor)
        }
    }
}

private fun DrawScope.drawReducedMotionToken(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
    ageMs: Float,
    isTransitioning: Boolean,
) {
    val alpha = if (isTransitioning) 0.35f + 0.65f * (ageMs / REDUCED_MOTION_FADE_MS).coerceIn(0f, 1f) else 1f
    drawTokenSlice(layoutResult, positioned, color.copy(alpha = alpha))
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
        val localAge = (ageMs - (index - start).coerceAtMost(5) * GRAPHEME_STAGGER_MS).coerceAtLeast(0f)
        val springVal = glyphSettleSpring(localAge)
        val fade = easeOutCubic((localAge / STREAM_FADE_MS).coerceIn(0f, 1f))
        val offsetY = (1f - springVal) * riseMaxPx
        val glyphScale = 0.95f + 0.05f * springVal
        val line = layoutResult.getLineForOffset(index)
        val lineTop = layoutResult.getLineTop(line)
        val lineBottom = layoutResult.getLineBottom(line)
        val box = layoutResult.getBoundingBox(index)
        val tint = if (localAge < 180f) lerp(enteringAccent, settledColor, (localAge / 180f).coerceIn(0f, 1f)) else settledColor
        val alpha = 0.18f + 0.82f * fade

        // Apply clipRect inside scale/translate in source layout coordinates so adjacent
        // wrapped lines and neighboring glyphs can never bleed during spring overshoot.
        scale(scaleX = glyphScale, scaleY = glyphScale, pivot = Offset(box.center.x, box.center.y + offsetY)) {
            translate(top = offsetY) {
                clipRect(
                    left = box.left,
                    top = lineTop,
                    right = box.right,
                    bottom = lineBottom,
                ) {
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
    val springVal = glyphSettleSpring(ageMs)
    val scaleFactor = 0.96f + 0.04f * springVal
    val alpha = 0.35f + 0.65f * easeOutCubic((ageMs / 190f).coerceIn(0f, 1f))
    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
        scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = rect.center) {
            clipRect(left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom) {
                drawText(layoutResult, color = color.copy(alpha = alpha))
            }
        }
    }
}

private fun DrawScope.drawTokenSlice(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
) {
    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
        clipRect(left = rect.left - 0.5f, top = rect.top, right = rect.right + 0.5f, bottom = rect.bottom) {
            drawText(layoutResult, color = color)
        }
    }
}

private fun tokenLineRects(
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

private fun buildParagraphModels(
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

private fun resolveLatestEventMs(paragraphs: List<TranscriptParagraphModel>): Long {
    val tokenMax = paragraphs.flatMap { it.tokens }.maxOfOrNull { it.localStartMs } ?: 0L
    val clauseMax = paragraphs.flatMap { it.clauses }.maxOfOrNull { it.phaseChangedMs } ?: 0L
    return maxOf(tokenMax, clauseMax)
}

private fun hasTransientAnimation(paragraphs: List<TranscriptParagraphModel>): Boolean =
    paragraphs.any { paragraph ->
        paragraph.tokens.any { it.token.phase == TranscriptTokenPhase.STREAMING || it.token.revisedFromText != null } ||
            paragraph.clauses.any { it.wasRefined && it.phaseChangedMs > 0L }
    }

private fun expressiveSpatialSpring(
    ageMs: Float,
    timeScale: Float,
): Float = dampedSpring(ageMs = ageMs, timeScale = timeScale, zeta = SPRING_ZETA, omega = SPRING_OMEGA)

private fun glyphSettleSpring(ageMs: Float): Float =
    dampedSpring(ageMs = ageMs, timeScale = 0.72f, zeta = GLYPH_SPRING_ZETA, omega = GLYPH_SPRING_OMEGA)

private fun dampedSpring(
    ageMs: Float,
    timeScale: Float,
    zeta: Float,
    omega: Float,
): Float {
    if (ageMs <= 0f) return 0f
    if (ageMs >= 680f * timeScale) return 1f
    val s = ageMs / (1_000f * timeScale)
    val dampedFreq = omega * sqrt(1f - zeta * zeta)
    val decay = exp(-zeta * omega * s)
    return 1f - decay * (cos(dampedFreq * s) + (zeta * omega / dampedFreq) * sin(dampedFreq * s))
}

private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
private val WHITESPACE = Regex("\\s+")
