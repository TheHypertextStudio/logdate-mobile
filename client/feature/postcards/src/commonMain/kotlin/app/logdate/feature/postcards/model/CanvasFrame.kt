package app.logdate.feature.postcards.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** What a canvas is exported as. */
@Serializable
enum class CanvasFormat {
    /** One image. */
    @SerialName("postcard")
    POSTCARD,

    /** Several images in order, all the same size. */
    @SerialName("carousel")
    CAROUSEL,
}

/**
 * The proportions of an exported image, such as 4:5.
 */
@Serializable
data class CanvasSize(
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0 && height > 0) { "A canvas size needs a positive width and height, got $width:$height" }
    }

    val ratio: Float get() = width.toFloat() / height

    /** This size in lowest terms, so 8:10 and 4:5 are one size. */
    fun reduced(): CanvasSize {
        val divisor = greatestCommonDivisor(width, height)
        return CanvasSize(width / divisor, height / divisor)
    }

    companion object {
        val SQUARE = CanvasSize(1, 1)
        val PORTRAIT = CanvasSize(4, 5)
        val TALL = CanvasSize(3, 4)
        val STORY = CanvasSize(9, 16)

        val presets = listOf(SQUARE, PORTRAIT, TALL, STORY)

        /** The widest and tallest proportions a canvas can take. */
        const val MIN_RATIO = 0.2f
        const val MAX_RATIO = 5f

        /** A size from two typed numbers, or null when they don't describe a usable shape. */
        fun of(
            width: Int,
            height: Int,
        ): CanvasSize? {
            if (width <= 0 || height <= 0) return null
            return CanvasSize(width, height).reduced().takeIf { it.ratio in MIN_RATIO..MAX_RATIO }
        }

        private tailrec fun greatestCommonDivisor(
            a: Int,
            b: Int,
        ): Int = if (b == 0) a else greatestCommonDivisor(b, a % b)
    }
}

/**
 * The part of the canvas that is exported.
 *
 * The canvas itself has no edges. The frame lies over it, so changing the format or the size never
 * changes what was placed: anything outside the frame stays on the canvas and is left out of the image.
 *
 * A carousel's slides sit side by side from [left], each [width] by [height], so one item can run across
 * several of them. [slideCount] is kept while the format is a postcard, so switching back restores it.
 *
 * @param size the chosen proportions, or null for a free postcard that grows with what is on it
 */
@Serializable
data class CanvasFrame(
    val format: CanvasFormat = CanvasFormat.POSTCARD,
    val size: CanvasSize? = null,
    val left: Float = 0f,
    val top: Float = 0f,
    val width: Float = SLIDE_WIDTH,
    val height: Float = SLIDE_WIDTH / CanvasSize.PORTRAIT.ratio,
    val slideCount: Int = MIN_SLIDES,
) {
    /** How many images this frame exports. */
    val imageCount: Int get() = if (format == CanvasFormat.CAROUSEL) slideCount else 1

    val isFree: Boolean get() = size == null

    /** The left edge of the slide at [index]. */
    fun slideLeft(index: Int): Float = left + index * width

    /** The slide that shows the canvas position [x], or null when it falls outside every slide. */
    fun slideAt(x: Float): Int? {
        val index = kotlin.math.floor((x - left) / width).toInt()
        return index.takeIf { it in 0 until imageCount }
    }

    companion object {
        /** Width of a new slide in canvas units. */
        const val SLIDE_WIDTH = 360f
        const val MIN_SLIDES = 2

        /** Instagram's limit for one post. */
        const val MAX_SLIDES = 20

        fun carousel(
            size: CanvasSize = CanvasSize.PORTRAIT,
            slideCount: Int = MIN_SLIDES,
        ): CanvasFrame =
            CanvasFrame(
                format = CanvasFormat.CAROUSEL,
                size = size,
                height = SLIDE_WIDTH / size.ratio,
                slideCount = slideCount.coerceIn(MIN_SLIDES, MAX_SLIDES),
            )
    }
}

/** An axis-aligned area of the canvas, in canvas units. */
data class CanvasArea(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun union(other: CanvasArea): CanvasArea =
        CanvasArea(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

    fun overlaps(other: CanvasArea): Boolean = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun expandedBy(margin: Float): CanvasArea = CanvasArea(left - margin, top - margin, right + margin, bottom + margin)
}

/** The area slide [index] exports. A free postcard covers [content] with a margin around it. */
fun CanvasFrame.exportArea(
    index: Int,
    content: CanvasArea?,
): CanvasArea {
    val fixed = CanvasArea(slideLeft(index), top, slideLeft(index) + width, top + height)
    if (!isFree || content == null) return fixed
    return content.expandedBy(FREE_MARGIN)
}

/**
 * The frame proportioned as [size], or free when [size] is null.
 *
 * A free postcard that gets a size keeps everything on it inside the frame. A frame that already had a size
 * keeps its width and center, so slides stay where they are.
 */
fun CanvasFrame.resized(
    size: CanvasSize?,
    content: CanvasArea?,
): CanvasFrame {
    if (size == null) return if (format == CanvasFormat.CAROUSEL) this else copy(size = null)
    if (isFree && content != null) return around(content.expandedBy(FREE_MARGIN), size)
    val newHeight = width / size.ratio
    return copy(size = size, top = top + (height - newHeight) / 2, height = newHeight)
}

/** The frame with its edges dragged to [width] by [height] around the same center. */
fun CanvasFrame.withDimensions(
    width: Float,
    height: Float,
): CanvasFrame {
    val newWidth = if (format == CanvasFormat.CAROUSEL) this.width else width.coerceAtLeast(MIN_FRAME_EDGE)
    val newHeight = height.coerceIn(newWidth / CanvasSize.MAX_RATIO, newWidth / CanvasSize.MIN_RATIO)
    return copy(
        size = nearestSize(newWidth / newHeight),
        left = left + (this.width - newWidth) / 2,
        top = top + (this.height - newHeight) / 2,
        width = newWidth,
        height = newHeight,
    )
}

/**
 * The frame exporting as [format] instead.
 *
 * A free postcard becomes slides tall enough for everything on it, and as many as it takes to reach the last
 * item. A carousel becomes a postcard that shows its first slide; the other slides stay on the canvas.
 */
fun CanvasFrame.reformatted(
    format: CanvasFormat,
    content: CanvasArea?,
): CanvasFrame {
    if (format == this.format) return this
    if (format == CanvasFormat.POSTCARD) return copy(format = format)
    if (content == null) return copy(format = format, size = size ?: CanvasSize.PORTRAIT).resized(size ?: CanvasSize.PORTRAIT, null)

    val area = if (isFree) content.expandedBy(FREE_MARGIN) else null
    val slide =
        if (area == null) {
            this
        } else {
            copy(
                size = CanvasSize.PORTRAIT,
                left = area.left,
                top = area.top,
                width = area.height * CanvasSize.PORTRAIT.ratio,
                height = area.height,
            )
        }
    val needed = kotlin.math.ceil((content.right - slide.left) / slide.width).toInt()
    return slide.copy(
        format = CanvasFormat.CAROUSEL,
        slideCount = maxOf(needed, slideCount).coerceIn(CanvasFrame.MIN_SLIDES, CanvasFrame.MAX_SLIDES),
    )
}

private fun CanvasFrame.around(
    area: CanvasArea,
    size: CanvasSize,
): CanvasFrame {
    val newWidth = maxOf(area.width, area.height * size.ratio)
    val newHeight = newWidth / size.ratio
    return copy(
        size = size,
        left = area.left - (newWidth - area.width) / 2,
        top = area.top - (newHeight - area.height) / 2,
        width = newWidth,
        height = newHeight,
    )
}

/** Dragged edges snap to a preset when they are this close to it, as a share of the ratio. */
private const val PRESET_SNAP = 0.015f

/** Dragged sizes are rounded to this many steps of height, which keeps the numbers short. */
private const val DRAGGED_SIZE_STEPS = 20

private fun nearestSize(ratio: Float): CanvasSize {
    CanvasSize.presets
        .firstOrNull { kotlin.math.abs(it.ratio - ratio) / it.ratio < PRESET_SNAP }
        ?.let { return it }
    return CanvasSize((ratio * DRAGGED_SIZE_STEPS).roundToInt().coerceAtLeast(1), DRAGGED_SIZE_STEPS).reduced()
}

/** Space a free postcard leaves around what is on it. */
const val FREE_MARGIN = 24f

private const val MIN_FRAME_EDGE = 80f
