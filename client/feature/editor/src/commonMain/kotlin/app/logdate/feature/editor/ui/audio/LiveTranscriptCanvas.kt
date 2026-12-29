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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.ui.platform.rememberSystemReduceMotion

/**
 * Renders live transcription paragraphs in a single text-layout pass per
 * paragraph so kerning, ligatures, line wraps, and RTL shaping never jump
 * while incoming glyphs settle on the baseline and enhancing clauses shimmer
 * behind unified rounded contours.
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
            lineHeight = MaterialTheme.typography.headlineMedium.lineHeight * LiveTranscriptTokens.LINE_HEIGHT_MULTIPLIER,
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
        verticalArrangement = Arrangement.spacedBy(LiveTranscriptTokens.ParagraphSpacing),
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
            mutableLongStateOf(clockMsOverride ?: latestEventMs + LiveTranscriptTokens.MAX_ANIMATION_WINDOW_MS)
        }

    LaunchedEffect(latestEventMs, clockMsOverride) {
        if (clockMsOverride != null) {
            animationClockMs.longValue = clockMsOverride
            return@LaunchedEffect
        }
        if (!hasTransientAnimation(paragraphs) || latestEventMs <= 0L) {
            animationClockMs.longValue = latestEventMs + LiveTranscriptTokens.MAX_ANIMATION_WINDOW_MS
            return@LaunchedEffect
        }
        val startFrameNanos = withFrameNanos { it }
        clockOriginMs.longValue = startFrameNanos / 1_000_000L
        while (true) {
            val frameNanos = withFrameNanos { it }
            val elapsed = (frameNanos / 1_000_000L - clockOriginMs.longValue).coerceAtLeast(0L)
            animationClockMs.longValue = latestEventMs + elapsed
            if (elapsed >= LiveTranscriptTokens.MAX_ANIMATION_WINDOW_MS) break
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
    val cycle = LiveTranscriptTokens.SHIMMER_CYCLE_MS
    if (clockMsOverride != null) {
        return (((clockMsOverride % cycle) + cycle) % cycle) / cycle.toFloat()
    }
    val hasRefining = paragraphs.any { paragraph -> paragraph.clauses.any { it.phase == TranscriptTokenPhase.REFINING } }
    if (!hasRefining || reduceMotion) return LiveTranscriptTokens.REDUCED_MOTION_SHIMMER_PHASE
    val infiniteTransition = rememberInfiniteTransition(label = "enhancing_clause_shimmer")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = cycle.toInt(), easing = LinearEasing)),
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
    val horizontalInsetPx = with(density) { LiveTranscriptTokens.HorizontalInset.toPx() }
    val riseMaxPx = with(density) { LiveTranscriptTokens.GlyphRise.toPx() }
    val metrics =
        PillMetrics(
            horizontalPaddingPx = with(density) { LiveTranscriptTokens.PillHorizontalPadding.toPx() },
            verticalInsetPx = with(density) { LiveTranscriptTokens.PillVerticalInset.toPx() },
            centerYOffsetPx = with(density) { LiveTranscriptTokens.PillVerticalCenterOffset.toPx() },
            cornerRadiusPx = with(density) { LiveTranscriptTokens.PillCornerRadius.toPx() },
            minHeightPx = with(density) { LiveTranscriptTokens.MinPillHeight.toPx() },
        )

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    this.text = AnnotatedString(paragraph.text)
                },
    ) {
        val textMaxWidthPx = with(density) { (maxWidth - LiveTranscriptTokens.HorizontalInset * 2).roundToPx().coerceAtLeast(1) }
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
                    .coerceAtLeast(LiveTranscriptTokens.MinParagraphHeight)
            }

        Canvas(modifier = Modifier.fillMaxWidth().height(heightDp)) {
            translate(left = horizontalInsetPx) {
                drawEnhancingBackgrounds(layoutResult, paragraph, palette, metrics, shimmerPhase, reduceMotion, nowMs)
                drawParagraphTokens(layoutResult, paragraph, palette, reduceMotion, nowMs, riseMaxPx, baseColor, isRecording)
            }
        }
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
        val isEntering = token.phase == TranscriptTokenPhase.STREAMING && ageMs < LiveTranscriptTokens.STREAM_ENTER_WINDOW_MS
        val isRevised = token.revisedFromText != null && ageMs < LiveTranscriptTokens.REVISED_TEXT_WINDOW_MS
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
    val progress = (ageMs / LiveTranscriptTokens.REDUCED_MOTION_FADE_MS).coerceIn(0f, 1f)
    val alpha =
        if (isTransitioning) {
            LiveTranscriptTokens.REDUCED_MOTION_MIN_ALPHA + LiveTranscriptTokens.REDUCED_MOTION_ALPHA_SPAN * progress
        } else {
            1f
        }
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

private fun DrawScope.drawTokenSlice(
    layoutResult: TextLayoutResult,
    positioned: PositionedToken,
    color: Color,
) {
    tokenLineRects(layoutResult, positioned.startChar, positioned.endChar).forEach { rect ->
        clipRect(left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom) {
            drawText(layoutResult, color = color)
        }
    }
}
