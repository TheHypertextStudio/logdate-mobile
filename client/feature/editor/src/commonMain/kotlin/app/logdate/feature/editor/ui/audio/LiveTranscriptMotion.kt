package app.logdate.feature.editor.ui.audio

import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Evaluates a damped harmonic step response from `0` to `1` over milliseconds.
 *
 * Lower damping ratios overshoot gently for container pops while higher ratios
 * settle cleanly on the baseline for text glyphs.
 */
internal data class DampedSpring(
    val dampingRatio: Float,
    val angularFrequency: Float,
    val timeScale: Float,
) {
    fun evaluate(ageMs: Float): Float {
        if (ageMs <= 0f) return 0f
        if (ageMs >= LiveTranscriptTokens.SPRING_SETTLE_CUTOFF_MS * timeScale) return 1f
        val seconds = ageMs / (MILLIS_PER_SECOND * timeScale)
        val dampedFreq = angularFrequency * sqrt(1f - dampingRatio * dampingRatio)
        val decay = exp(-dampingRatio * angularFrequency * seconds)
        val harmonic = cos(dampedFreq * seconds) + (dampingRatio * angularFrequency / dampedFreq) * sin(dampedFreq * seconds)
        return 1f - decay * harmonic
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000f
    }
}

internal fun easeOutCubic(progress: Float): Float = 1f - (1f - progress).pow(3)

/** Shared timing, spring, geometry, and color-blending tokens for live transcript rendering. */
internal object LiveTranscriptTokens {
    const val GRAPHEME_STAGGER_MS = 12L
    const val MAX_STAGGER_GLYPH_INDEX = 5
    const val STREAM_ENTER_WINDOW_MS = 300f
    const val STREAM_FADE_MS = 160f
    const val STREAM_TINT_BLEND_MS = 180f
    const val REVISED_TEXT_WINDOW_MS = 280f
    const val REVISED_FADE_MS = 190f
    const val ENHANCE_ENTER_FADE_MS = 220f
    const val ENHANCE_SETTLE_MS = 550f
    const val ENHANCE_POP_MS = 240f
    const val SHIMMER_CYCLE_MS = 1_200L
    const val REDUCED_MOTION_FADE_MS = 120f
    const val MAX_ANIMATION_WINDOW_MS = 580L
    const val SPRING_SETTLE_CUTOFF_MS = 680f

    const val LINE_HEIGHT_MULTIPLIER = 1.22f
    const val ENTERING_GLYPH_MIN_SCALE = 0.95f
    const val ENTERING_GLYPH_SCALE_SPAN = 0.05f
    const val ENTERING_GLYPH_MIN_ALPHA = 0.18f
    const val ENTERING_GLYPH_ALPHA_SPAN = 0.82f
    const val REVISED_GLYPH_MIN_SCALE = 0.96f
    const val REVISED_GLYPH_SCALE_SPAN = 0.04f
    const val REVISED_GLYPH_MIN_ALPHA = 0.35f
    const val REVISED_GLYPH_ALPHA_SPAN = 0.65f
    const val REDUCED_MOTION_MIN_ALPHA = 0.35f
    const val REDUCED_MOTION_ALPHA_SPAN = 0.65f

    const val REFINING_PILL_MIN_SCALE = 0.96f
    const val REFINING_PILL_SCALE_SPAN = 0.04f
    const val REFINING_PILL_MIN_HEIGHT_RATIO = 0.94f
    const val REFINING_PILL_HEIGHT_RATIO_SPAN = 0.06f
    const val REFINING_PILL_ALPHA = 0.90f
    const val SHIMMER_BAND_ALPHA = 0.88f
    const val SHIMMER_BAND_HALF_WIDTH = 0.38f
    const val SHIMMER_SWEEP_RANGE = 1.6f
    const val SHIMMER_SWEEP_ORIGIN = -0.3f
    const val REDUCED_MOTION_SHIMMER_PHASE = 0.5f

    const val SETTLING_PILL_MAX_ALPHA = 0.86f
    const val SETTLING_PILL_POP_AMPLITUDE = 0.042f
    const val SETTLING_TINT_RAMP_MULTIPLIER = 1.4f
    const val REVISED_MERGE_MAX_GAP_MULTIPLIER = 3.5f

    val GlyphRise = 1.5.dp
    val HorizontalInset = 8.dp
    val PillHorizontalPadding = 5.5.dp
    val PillVerticalInset = 2.dp
    val PillVerticalCenterOffset = 1.dp
    val PillCornerRadius = 11.dp
    val MinPillHeight = 8.dp
    val ParagraphSpacing = 18.dp
    val MinParagraphHeight = 28.dp

    val ClauseEntranceSpring = DampedSpring(dampingRatio = 0.58f, angularFrequency = 19.0f, timeScale = 0.75f)
    val GlyphSettleSpring = DampedSpring(dampingRatio = 0.88f, angularFrequency = 22.0f, timeScale = 0.72f)
}
