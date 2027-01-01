package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.logdate.feature.postcards.model.CanvasArea
import kotlin.math.floor
import kotlin.math.roundToInt

/** How many pixels at each side of the canvas are under controls. Slides fit between them and run on below them. */
data class CanvasPadding(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
)

/** How much of a canvas is under the controls around it: [goal] once they have settled, and [now] on the way there. */
@Stable
class CoveredCanvas {
    var goal by mutableStateOf(CanvasPadding())
        internal set
    var now by mutableStateOf(CanvasPadding())
        internal set
}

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
 * How a screen lays the slides out while nobody has zoomed, in pixels.
 *
 * @param margin the least room around the slides
 * @param gap how far apart the slides lie
 * @param peek how much room is kept beside a slide for the edge of the next one
 * @param isCentered whether the slide in view is always in the middle, also when it is the first or last
 * @param dim how dark the slides beside the one in view are, where there is at least [roomToDim] for them
 */
data class SlideArrangement(
    val margin: Float,
    val gap: Float = 0f,
    val peek: Float = margin * PEEK_MARGINS + gap,
    val surroundings: Float = 1f,
    val isCentered: Boolean = false,
    val dim: Float = 0f,
    val roomToDim: Float = 0f,
)

/**
 * The position that fits [subject] into [viewport].
 *
 * Slides are as tall as the viewport while one fits its width with the next showing at the edge, so a wide
 * window shows more slides, not smaller ones. The first and last slide sit against the margin; slides
 * between them are centered. All of that happens between the [padding].
 */
fun fitPosition(
    subject: ViewportSubject,
    viewport: Size,
    arrangement: SlideArrangement,
    padding: CanvasPadding = CanvasPadding(),
): ViewportPosition {
    val margin = arrangement.margin
    val gap = arrangement.gap
    val width = viewport.width - padding.left - padding.right
    val height = viewport.height - padding.top - padding.bottom
    val scale =
        minOf(
            subject.scaleAcross(width, arrangement),
            (height - 2 * margin) / subject.area.height,
        ).coerceAtLeast(MIN_FIT_SCALE)
    val strip = subject.area.width * scale + (subject.slideCount - 1) * gap
    val y = (height - subject.area.height * scale) / 2 - subject.area.top * scale
    val middle =
        (subject.focus?.let { it - subject.area.left } ?: ((subject.slide + 0.5f) * subject.slideWidth)) * scale + subject.slide * gap
    val centered = width / 2 - middle
    val stripLeft =
        when {
            arrangement.isCentered -> centered
            strip <= width - 2 * margin -> (width - strip) / 2
            else -> centered.coerceIn(width - margin - strip, margin)
        }
    return ViewportPosition(
        scale = scale,
        offset = Offset(padding.left + stripLeft - subject.area.left * scale, padding.top + y),
        gap = gap,
        surroundings = arrangement.surroundings,
        dim = if ((width - subject.slideWidth * scale) / 2 >= arrangement.roomToDim) arrangement.dim else 0f,
    )
}

/** How tall a viewport of [width] has to be to show a slide as wide as it can get. */
internal fun ViewportSubject.heightAcross(
    width: Float,
    arrangement: SlideArrangement,
): Float = area.height * scaleAcross(width, arrangement) + 2 * arrangement.margin

/** The scale that fits one slide across [width], with a little of the next one when there are several. */
private fun ViewportSubject.scaleAcross(
    width: Float,
    arrangement: SlideArrangement,
): Float {
    val peek = if (slideCount > 1) arrangement.peek else 0f
    return ((width - 2 * arrangement.margin - peek) / slideWidth).coerceAtLeast(MIN_FIT_SCALE)
}

/**
 * Pan and zoom of the canvas on one screen.
 *
 * @param slides where the slides are, which the next screen that shows them takes over
 */
@Stable
class CanvasViewportState(
    val slides: SlidesPosition = SlidesPosition(),
) {
    val scale: Float get() = slides.current.scale
    var offset: Offset
        get() = slides.current.offset
        internal set(value) {
            slides.current = slides.current.copy(offset = value)
        }
    var size by mutableStateOf(Size.Zero)
        internal set

    /** The sides of the canvas that lie under controls. The layout around the canvas keeps it up to date. */
    val covered = CoveredCanvas()

    /** True once someone has pinched the canvas. It stops following the slide until they go back to it. */
    var isZoomed by mutableStateOf(false)
        internal set

    fun toCanvas(screen: Offset): Offset = (screen - offset) / scale

    fun toScreen(canvas: Offset): Offset = canvas * scale + offset

    /** The canvas position in the middle of what no control covers, where new items go. */
    val center: Offset
        get() =
            covered.goal.let { padding ->
                toCanvas(Offset(padding.left + size.width - padding.right, padding.top + size.height - padding.bottom) / 2f)
            }

    internal fun zoomBy(
        factor: Float,
        around: Offset,
        pan: Offset,
        limits: ClosedFloatingPointRange<Float>,
    ) {
        val pinned = toCanvas(around)
        val next = (scale * factor).coerceIn(limits)
        slides.current = slides.current.copy(scale = next, offset = around + pan - pinned * next)
        isZoomed = true
    }

    /**
     * Takes a new [size] and fits the canvas to it at once, before anything is drawn, so the canvas never shows at the
     * wrong size first. It stays put while [isHeld] or zoomed, and where another screen just showed the same slides.
     */
    internal fun resize(
        size: Size,
        isHeld: Boolean,
        fit: (Size) -> ViewportPosition,
    ) {
        if (size == this.size) return
        val isTakingOver = this.size.isEmpty() && slides.isPlaced
        this.size = size
        if (size.isEmpty() || isZoomed || isHeld || isTakingOver) return
        slides.current = fit(size)
        slides.isPlaced = true
    }
}

@Composable
fun rememberCanvasViewportState(slides: SlidesPosition = remember { SlidesPosition() }): CanvasViewportState =
    remember(slides) { CanvasViewportState(slides) }

/** How far each slide lies from the one before it, on screen. */
internal fun CanvasViewportState.pitch(subject: ViewportSubject): Float = subject.slideWidth * scale + slides.current.gap

/** The slide at the [screen] position, or null beside all of them. */
internal fun CanvasViewportState.slideAt(
    screen: Offset,
    subject: ViewportSubject,
): Int? {
    val fromStart = screen.x - offset.x - subject.area.left * scale
    return floor(fromStart / pitch(subject)).toInt().takeIf { it in 0 until subject.slideCount }
}

/** The slide in the middle of what no control covers, with how far it is on the way to the next: 1.5 is between two slides. */
internal fun CanvasViewportState.slideProgress(subject: ViewportSubject): Float {
    val padding = covered.goal
    val middle = (padding.left + size.width - padding.right) / 2
    return (middle - offset.x - (subject.area.left + subject.slideWidth / 2) * scale) / pitch(subject)
}

private const val PEEK_MARGINS = 0.5f
private const val MIN_FIT_SCALE = 0.01f
