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

/**
 * What the viewport shows when nobody has zoomed: slides of [slideWidth] side by side across [area], with
 * [slide] in view.
 */
data class ViewportSubject(
    val area: CanvasArea,
    val slideWidth: Float,
    val slide: Int,
) {
    val slideCount: Int get() = (area.width / slideWidth).roundToInt().coerceAtLeast(1)
}

/**
 * The position that fits [subject] into [viewport].
 *
 * Slides are as tall as the viewport while one fits its width with the next showing at the edge, so a wide
 * window shows more slides, not smaller ones. The first and last slide sit against the [margin]; slides
 * between them are centered.
 */
fun fitPosition(
    subject: ViewportSubject,
    viewport: Size,
    margin: Float,
): ViewportPosition {
    val scale =
        minOf(
            subject.scaleAcross(viewport.width, margin),
            (viewport.height - 2 * margin) / subject.area.height,
        ).coerceAtLeast(MIN_FIT_SCALE)
    val strip = subject.area.width * scale
    val y = (viewport.height - subject.area.height * scale) / 2 - subject.area.top * scale
    val stripLeft =
        if (strip <= viewport.width - 2 * margin) {
            (viewport.width - strip) / 2
        } else {
            val slideWidth = subject.slideWidth * scale
            ((viewport.width - slideWidth) / 2 - subject.slide * slideWidth).coerceIn(viewport.width - margin - strip, margin)
        }
    return ViewportPosition(scale, Offset(stripLeft - subject.area.left * scale, y))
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

    /** True once someone has pinched the canvas. It stops following the slide until they go back to it. */
    var isZoomed by mutableStateOf(false)
        internal set

    fun toCanvas(screen: Offset): Offset = (screen - offset) / scale

    fun toScreen(canvas: Offset): Offset = canvas * scale + offset

    /** The canvas position in the middle of the screen area, where new items go. */
    val center: Offset get() = toCanvas(Offset(size.width / 2, size.height / 2))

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
     * Takes a new [size] and fits the canvas to it at once, before anything is drawn, so the canvas never shows
     * at the wrong size first. It stays put while [isHeld] or zoomed.
     */
    internal fun resize(
        size: Size,
        isHeld: Boolean,
        fit: (Size) -> ViewportPosition,
    ) {
        if (size == this.size) return
        this.size = size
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
