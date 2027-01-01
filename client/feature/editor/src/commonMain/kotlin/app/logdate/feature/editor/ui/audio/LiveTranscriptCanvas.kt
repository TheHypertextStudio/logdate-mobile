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
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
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
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
    clockMsOverride: Long? = null,
) {
    val systemReduceMotion by rememberSystemReduceMotion()
    val reduceMotion = reduceMotionOverride ?: systemReduceMotion
    val paragraphs = remember(text, liveFrame, isRefining) { buildParagraphModels(text, liveFrame, isRefining) }
    val latestEventMs = remember(paragraphs) { resolveLatestEventMs(paragraphs) }
    val clockMs = rememberTranscriptClockMs(paragraphs, latestEventMs, clockMsOverride)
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
                clockMs = clockMs,
                isRecording = isRecording,
            )
        }
    }
}

@Composable
private fun rememberTranscriptClockMs(
    paragraphs: List<TranscriptParagraphModel>,
    latestEventMs: Long,
    clockMsOverride: Long?,
): LongState {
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
    return animationClockMs
}

@Composable
private fun rememberShimmerPhase(
    paragraphs: List<TranscriptParagraphModel>,
    reduceMotion: Boolean,
    clockMsOverride: Long?,
): State<Float> {
    val cycle = LiveTranscriptTokens.SHIMMER_CYCLE_MS
    if (clockMsOverride != null) {
        return rememberUpdatedState((((clockMsOverride % cycle) + cycle) % cycle) / cycle.toFloat())
    }
    val hasRefining = paragraphs.any { paragraph -> paragraph.clauses.any { it.phase == TranscriptTokenPhase.REFINING } }
    if (!hasRefining || reduceMotion) return rememberUpdatedState(LiveTranscriptTokens.REDUCED_MOTION_SHIMMER_PHASE)
    val infiniteTransition = rememberInfiniteTransition(label = "enhancing_clause_shimmer")
    return infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = cycle.toInt(), easing = LinearEasing)),
        label = "Enhancing shimmer sweep",
    )
}

/**
 * Draws one paragraph in three layers, so that animating the newest words never redraws the rest of
 * a long recording: the pills behind the text, the words at rest, and the words still moving. Only
 * the first and last read the clock. The middle one is recorded again when a word comes to rest.
 */
@Composable
private fun LiveTranscriptParagraph(
    paragraph: TranscriptParagraphModel,
    textStyle: TextStyle,
    palette: TranscriptPalette,
    shimmerPhase: State<Float>,
    reduceMotion: Boolean,
    clockMs: LongState,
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
            remember(paragraph.text, textStyle, textMaxWidthPx) {
                textMeasurer.measure(
                    text = AnnotatedString(paragraph.text),
                    style = textStyle,
                    constraints = Constraints(maxWidth = textMaxWidthPx),
                )
            }
        val heightDp =
            with(density) {
                layoutResult.size.height
                    .toDp()
                    .coerceAtLeast(LiveTranscriptTokens.MinParagraphHeight)
            }

        val moving by remember(paragraph, clockMs) {
            derivedStateOf { movingTokenIndices(paragraph.tokens, clockMs.longValue) }
        }
        val runs = remember(paragraph, moving, isRecording) { restingRuns(paragraph.tokens, moving, isRecording) }

        Canvas(modifier = Modifier.fillMaxWidth().height(heightDp)) {
            translate(left = horizontalInsetPx) {
                drawEnhancingBackgrounds(layoutResult, paragraph, palette, metrics, shimmerPhase.value, reduceMotion, clockMs.longValue)
            }
        }
        // Its own layer keeps the recorded text while the layers around it redraw every frame.
        Canvas(modifier = Modifier.fillMaxWidth().height(heightDp).graphicsLayer()) {
            translate(left = horizontalInsetPx) {
                if (paragraph.tokens.isEmpty()) {
                    drawText(layoutResult, color = baseColor)
                } else {
                    drawRestingRuns(layoutResult, runs, palette)
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(heightDp)) {
            translate(left = horizontalInsetPx) {
                drawMovingTokens(
                    layoutResult = layoutResult,
                    tokens = moving.map(paragraph.tokens::get),
                    palette = palette,
                    reduceMotion = reduceMotion,
                    nowMs = clockMs.longValue,
                    riseMaxPx = riseMaxPx,
                    isRecording = isRecording,
                )
            }
        }
    }
}
