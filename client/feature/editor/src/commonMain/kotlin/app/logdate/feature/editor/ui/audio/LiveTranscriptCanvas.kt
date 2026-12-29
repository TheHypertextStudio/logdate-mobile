@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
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
import kotlin.math.pow

private const val GRAPHEME_STAGGER_MS = 20L
private const val STREAM_ENTER_MS = 220f
private const val DIFF_CROSSFADE_MS = 180f
private const val DIFF_WASH_MS = 350f
private const val REDUCED_MOTION_FADE_MS = 120f
private const val MAX_ANIMATION_WINDOW_MS = 450L

private data class PositionedToken(
    val token: LiveTranscriptToken,
    val startChar: Int,
    val endChar: Int,
    val localStartMs: Long,
)

private data class TranscriptParagraphModel(
    val text: String,
    val tokens: List<PositionedToken>,
    val isLatest: Boolean,
    val hasActiveStreaming: Boolean,
)

/**
 * Renders live transcription paragraphs in a single text-layout pass per
 * paragraph so kerning, ligatures, line wraps, and RTL shaping never jump
 * as words stream in or refine in place.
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

    val paragraphs =
        remember(text, liveFrame, isRefining) {
            buildParagraphModels(text = text, liveFrame = liveFrame, isRefining = isRefining)
        }

    val rawLevel = if (isRecording) (audioLevels.lastOrNull() ?: 0f).coerceIn(0f, 1f) else 0f
    val smoothedLevel by animateFloatAsState(
        targetValue = rawLevel,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 400f),
        label = "Speaking frontier level",
    )

    val latestEventMs =
        remember(paragraphs) {
            paragraphs
                .flatMap { it.tokens }
                .maxOfOrNull { it.localStartMs }
                ?: 0L
        }

    val clockOriginMs = remember { mutableLongStateOf(0L) }
    val animationClockMs =
        remember(latestEventMs, clockMsOverride) {
            mutableLongStateOf(clockMsOverride ?: latestEventMs + MAX_ANIMATION_WINDOW_MS)
        }

    LaunchedEffect(latestEventMs, reduceMotion, clockMsOverride) {
        if (clockMsOverride != null) {
            animationClockMs.longValue = clockMsOverride
            return@LaunchedEffect
        }
        val activeTokens =
            paragraphs.any { paragraph ->
                paragraph.tokens.any {
                    it.token.phase == TranscriptTokenPhase.STREAMING || it.token.revisedFromText != null
                }
            }
        if (!activeTokens || latestEventMs <= 0L) {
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

    val textStyle =
        MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Normal,
            textDirection = TextDirection.Content,
        )
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val frontierColor = MaterialTheme.colorScheme.error
    val highlightColor = MaterialTheme.colorScheme.primaryContainer

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        paragraphs.forEach { paragraph ->
            LiveTranscriptParagraph(
                paragraph = paragraph,
                textStyle = textStyle,
                onSurface = onSurface,
                onSurfaceVariant = onSurfaceVariant,
                frontierColor = frontierColor,
                highlightColor = highlightColor,
                smoothedLevel = smoothedLevel,
                showFrontier = isRecording && paragraph.isLatest,
                isRefining = isRefining && paragraph.isLatest,
                reduceMotion = reduceMotion,
                nowMs = clockMsOverride ?: animationClockMs.longValue,
            )
        }
    }
}

@Composable
private fun LiveTranscriptParagraph(
    paragraph: TranscriptParagraphModel,
    textStyle: TextStyle,
    onSurface: Color,
    onSurfaceVariant: Color,
    frontierColor: Color,
    highlightColor: Color,
    smoothedLevel: Float,
    showFrontier: Boolean,
    isRefining: Boolean,
    reduceMotion: Boolean,
    nowMs: Long,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseColor =
        if (isRefining || paragraph.hasActiveStreaming) {
            onSurfaceVariant
        } else {
            onSurface
        }

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    this.text = AnnotatedString(paragraph.text)
                },
    ) {
        val maxWidthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val layoutResult =
            remember(paragraph.text, textStyle, maxWidthPx, baseColor) {
                textMeasurer.measure(
                    text = AnnotatedString(paragraph.text),
                    style = textStyle.copy(color = baseColor),
                    constraints = Constraints(maxWidth = maxWidthPx),
                )
            }
        val heightDp =
            with(density) {
                layoutResult.size.height
                    .toDp()
                    .coerceAtLeast(24.dp)
            }
        val riseMaxPx = with(density) { 4.dp.toPx() }
        val pillPaddingPx = with(density) { 3.dp.toPx() }
        val pillInsetYPx = with(density) { 1.dp.toPx() }
        val pillRadiusPx = with(density) { 6.dp.toPx() }
        val frontierGapPx = with(density) { 7.dp.toPx() }
        val caretWidthPx = with(density) { 2.5.dp.toPx() }
        val glowMinRadiusPx = with(density) { 10.dp.toPx() }
        val glowMaxRadiusPx = with(density) { 18.dp.toPx() }

        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(heightDp),
        ) {
            if (showFrontier && paragraph.text.isNotEmpty()) {
                val lastIndex = paragraph.text.lastIndex
                val lastBox = layoutResult.getBoundingBox(lastIndex)
                val isRtl = layoutResult.getBidiRunDirection(lastIndex) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl
                val centerX =
                    if (isRtl) {
                        (lastBox.left - frontierGapPx).coerceAtLeast(caretWidthPx)
                    } else {
                        (lastBox.right + frontierGapPx).coerceAtMost(size.width - caretWidthPx)
                    }
                val centerY = lastBox.center.y
                val center = Offset(centerX, centerY)
                val radius = glowMinRadiusPx + (glowMaxRadiusPx - glowMinRadiusPx) * smoothedLevel
                val auraAlpha = 0.08f + 0.16f * smoothedLevel
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors = listOf(frontierColor.copy(alpha = auraAlpha), Color.Transparent),
                            center = center,
                            radius = radius,
                        ),
                    radius = radius,
                    center = center,
                )
                val caretHeight = (lastBox.height * (0.42f + 0.36f * smoothedLevel)).coerceAtLeast(8f)
                drawRoundRect(
                    color = frontierColor.copy(alpha = 0.45f + 0.50f * smoothedLevel),
                    topLeft = Offset(centerX - caretWidthPx / 2f, centerY - caretHeight / 2f),
                    size = Size(caretWidthPx, caretHeight),
                    cornerRadius = CornerRadius(caretWidthPx / 2f, caretWidthPx / 2f),
                )
            }

            if (paragraph.tokens.isEmpty()) {
                drawText(layoutResult, color = baseColor)
                return@Canvas
            }

            paragraph.tokens.forEach { positioned ->
                val token = positioned.token
                val ageMs = (nowMs - positioned.localStartMs).coerceAtLeast(0L).toFloat()
                val isRevised = token.revisedFromText != null && ageMs < DIFF_WASH_MS
                val isEnteringStream = token.phase == TranscriptTokenPhase.STREAMING && ageMs < STREAM_ENTER_MS + 160f

                if (isRevised) {
                    val washProgress = (ageMs / DIFF_WASH_MS).coerceIn(0f, 1f)
                    val washAlpha = 0.58f * (1f - easeOutCubic(washProgress))
                    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
                        drawRoundRect(
                            color = highlightColor.copy(alpha = washAlpha),
                            topLeft = Offset(rect.left - pillPaddingPx, rect.top + pillInsetYPx),
                            size = Size(rect.width + pillPaddingPx * 2f, (rect.height - pillInsetYPx * 2f).coerceAtLeast(4f)),
                            cornerRadius = CornerRadius(pillRadiusPx, pillRadiusPx),
                        )
                    }
                }

                val targetColor =
                    when (token.phase) {
                        TranscriptTokenPhase.STREAMING,
                        TranscriptTokenPhase.REFINING,
                        -> onSurfaceVariant

                        TranscriptTokenPhase.SETTLED -> onSurface
                    }

                if (reduceMotion) {
                    val alpha =
                        if (isEnteringStream || isRevised) {
                            val p = (ageMs / REDUCED_MOTION_FADE_MS).coerceIn(0f, 1f)
                            0.35f + 0.65f * p
                        } else {
                            1f
                        }
                    drawTokenSlice(layoutResult, positioned, targetColor.copy(alpha = alpha), offsetY = 0f)
                } else if (isEnteringStream) {
                    drawGraphemeStaggeredToken(
                        layoutResult = layoutResult,
                        positioned = positioned,
                        color = targetColor,
                        ageMs = ageMs,
                        riseMaxPx = riseMaxPx,
                    )
                } else if (isRevised) {
                    val progress = easeOutCubic((ageMs / DIFF_CROSSFADE_MS).coerceIn(0f, 1f))
                    val alpha = 0.25f + 0.75f * progress
                    drawTokenSlice(layoutResult, positioned, targetColor.copy(alpha = alpha), offsetY = 0f)
                } else {
                    drawTokenSlice(layoutResult, positioned, targetColor, offsetY = 0f)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGraphemeStaggeredToken(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
    ageMs: Float,
    riseMaxPx: Float,
) {
    val start = positioned.startChar.coerceIn(0, layoutResult.layoutInput.text.length)
    val end = positioned.endChar.coerceIn(start, layoutResult.layoutInput.text.length)
    for (index in start until end) {
        val localIdx = (index - start).coerceAtMost(8)
        val rawProgress = ((ageMs - localIdx * GRAPHEME_STAGGER_MS) / STREAM_ENTER_MS).coerceIn(0f, 1f)
        val eased = easeOutCubic(rawProgress)
        val line = layoutResult.getLineForOffset(index)
        val lineTop = layoutResult.getLineTop(line)
        val lineBottom = layoutResult.getLineBottom(line)
        val box = layoutResult.getBoundingBox(index)
        val alpha = 0.28f + 0.50f * eased
        val offsetY = (1f - eased) * riseMaxPx
        // Shift the line clip by offsetY so adjacent lines cannot bleed into rising glyphs.
        clipRect(
            left = box.left - 0.5f,
            top = lineTop + offsetY,
            right = box.right + 0.5f,
            bottom = lineBottom + offsetY,
        ) {
            translate(top = offsetY) {
                drawText(layoutResult, color = color.copy(alpha = alpha))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTokenSlice(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
    offsetY: Float,
) {
    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
        clipRect(left = rect.left - 0.5f, top = rect.top + offsetY, right = rect.right + 0.5f, bottom = rect.bottom + offsetY) {
            translate(top = offsetY) {
                drawText(layoutResult, color = color)
            }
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
                Rect(
                    left = box.left,
                    top = lineTop,
                    right = box.right,
                    bottom = lineBottom,
                )
            } else {
                Rect(
                    left = minOf(existing.left, box.left),
                    top = lineTop,
                    right = maxOf(existing.right, box.right),
                    bottom = lineBottom,
                )
            }
    }
    return rectsByLine.values.toList()
}

private fun buildParagraphModels(
    text: String,
    liveFrame: LiveTranscriptFrame?,
    isRefining: Boolean,
): List<TranscriptParagraphModel> {
    if (liveFrame == null || liveFrame.clauses.isEmpty()) {
        return buildPlainParagraphModels(text, isRefining)
    }
    return buildClauseParagraphModels(liveFrame.clauses)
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
                PositionedToken(
                    token = LiveTranscriptToken("p$index-w$wordIndex", word, phase, firstSeenEpochMs = 0L),
                    startChar = start,
                    endChar = builder.length,
                    localStartMs = 0L,
                )
            }
        TranscriptParagraphModel(builder.toString(), tokens, isLatest = index == chunks.lastIndex, hasActiveStreaming = false)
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
        val positioned = mutableListOf<PositionedToken>()
        var hasStreaming = false
        paragraphClauses.forEach { clause ->
            if (clause.phase == TranscriptTokenPhase.STREAMING) hasStreaming = true
            clause.tokens.forEach { token ->
                if (builder.isNotEmpty()) builder.append(' ')
                val start = builder.length
                builder.append(token.text)
                positioned += PositionedToken(token, start, builder.length, token.firstSeenEpochMs)
            }
        }
        TranscriptParagraphModel(builder.toString(), positioned, isLatest = pIndex == grouped.lastIndex, hasActiveStreaming = hasStreaming)
    }
}

private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
private val WHITESPACE = Regex("\\s+")
