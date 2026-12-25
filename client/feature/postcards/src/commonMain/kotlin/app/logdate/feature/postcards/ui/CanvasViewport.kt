package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import app.logdate.feature.postcards.model.CanvasArea
import kotlin.math.roundToInt

/** Where the canvas sits on screen: [scale] is pixels per canvas unit, [offset] is where the canvas origin lands. */
data class ViewportPosition(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
)

/** How many pixels at each side of the canvas are under controls. Slides fit between them and run on below them. */
data class CanvasPadding(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
)

/**
 * What the viewport shows when nobody has zoomed: slides of [slideWidth] side by side across [area], with
 * [slide] in view.
 *
 * @param focus the middle of an item that lies across two slides, which is then centered instead of one slide
 */
data class ViewportSubject(
    val area: CanvasArea,
    val slideWidth: Float,
    val slide: Int,
    val focus: Float? = null,
) {
    val slideCount: Int get() = (area.width / slideWidth).roundToInt().coerceAtLeast(1)
}

/**
 * The position that fits [subject] into [viewport].
 *
 * Slides are as tall as the viewport while one fits its width with the next showing at the edge, so a wide
 * window shows more slides, not smaller ones. The first and last slide sit against the [margin]; slides
 * between them are centered. All of that happens between the [padding].
 */
fun fitPosition(
    subject: ViewportSubject,
    viewport: Size,
    margin: Float,
    padding: CanvasPadding = CanvasPadding(),
): ViewportPosition {
    val width = viewport.width - padding.left - padding.right
    val height = viewport.height - padding.top - padding.bottom
    val scale =
        minOf(
            subject.scaleAcross(width, margin),
            (height - 2 * margin) / subject.area.height,
        ).coerceAtLeast(MIN_FIT_SCALE)
    val strip = subject.area.width * scale
    val y = (height - subject.area.height * scale) / 2 - subject.area.top * scale
    val stripLeft =
        if (strip <= width - 2 * margin) {
            (width - strip) / 2
        } else {
            val middle = subject.focus?.let { it - subject.area.left } ?: ((subject.slide + 0.5f) * subject.slideWidth)
            (width / 2 - middle * scale).coerceIn(width - margin - strip, margin)
        }
    return ViewportPosition(scale, Offset(padding.left + stripLeft - subject.area.left * scale, padding.top + y))
}

/** How tall a viewport of [width] has to be to show a slide as wide as it can get. */
internal fun ViewportSubject.heightAcross(
    width: Float,
    margin: Float,
): Float = area.height * scaleAcross(width, margin) + 2 * margin

/** The scale that fits one slide across [width], with a little of the next one when there are several. */
private fun ViewportSubject.scaleAcross(
    width: Float,
    margin: Float,
): Float {
    val peek = if (slideCount > 1) margin * PEEK_MARGINS else 0f
    return ((width - 2 * margin - peek) / slideWidth).coerceAtLeast(MIN_FIT_SCALE)
}

/** Pan and zoom of the canvas on screen. */
@Stable
class CanvasViewportState {
    var scale by mutableFloatStateOf(1f)
        internal set
    var offset by mutableStateOf(Offset.Zero)
        internal set
    var size by mutableStateOf(Size.Zero)
        internal set

    /** The sides of the canvas that lie under controls. The layout around the canvas sets it as it is measured. */
    var padding by mutableStateOf(CanvasPadding())
        internal set

    /** True once someone has pinched the canvas. It stops following the slide until they go back to it. */
    var isZoomed by mutableStateOf(false)
        internal set

    fun toCanvas(screen: Offset): Offset = (screen - offset) / scale

    fun toScreen(canvas: Offset): Offset = canvas * scale + offset

    /** The canvas position in the middle of what no control covers, where new items go. */
    val center: Offset
        get() = toCanvas(Offset(padding.left + size.width - padding.right, padding.top + size.height - padding.bottom) / 2f)

    private var fittedPadding = CanvasPadding()

    internal fun zoomBy(
        factor: Float,
        around: Offset,
        pan: Offset,
        limits: ClosedFloatingPointRange<Float>,
    ) {
        val pinned = toCanvas(around)
        scale = (scale * factor).coerceIn(limits)
        offset = around + pan - pinned * scale
        isZoomed = true
    }

    /**
     * Takes a new [size] and [padding] and fits the canvas to it at once, before anything is drawn, so the canvas never shows
     * at the wrong size first. It stays put while [isHeld] or zoomed.
     */
    internal fun resize(
        size: Size,
        padding: CanvasPadding,
        isHeld: Boolean,
        fit: (Size) -> ViewportPosition,
    ) {
        if (size == this.size && padding == fittedPadding) return
        this.size = size
        fittedPadding = padding
        if (!size.isEmpty() && !isZoomed && !isHeld) snapTo(fit(size))
    }

    internal fun snapTo(position: ViewportPosition) {
        scale = position.scale
        offset = position.offset
    }

    internal suspend fun animateTo(
        position: ViewportPosition,
        spec: AnimationSpec<Float>,
    ) {
        val from = ViewportPosition(scale, offset)
        if (from == position) return
        animate(0f, 1f, animationSpec = spec) { progress, _ ->
            scale = from.scale + (position.scale - from.scale) * progress
            offset = lerp(from.offset, position.offset, progress)
        }
        snapTo(position)
    }
}

@Composable
fun rememberCanvasViewportState(): CanvasViewportState = remember { CanvasViewportState() }

private const val PEEK_MARGINS = 0.5f
private const val MIN_FIT_SCALE = 0.01f
