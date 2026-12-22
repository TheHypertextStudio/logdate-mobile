package app.logdate.feature.postcards.model

import app.logdate.shared.model.PhotoPresentation
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A single element on a Postcard canvas.
 *
 * Elements are positioned in an unbounded, origin-based coordinate space using
 * density-independent units. Each element has a [transform] defining its position,
 * rotation, and scale, and a [zIndex] controlling draw order.
 */
@Serializable
sealed interface CanvasElement {
    val id: Uuid
    val transform: ElementTransform
    val zIndex: Int

    /**
     * A photo pulled from a LogDate moment.
     *
     * This is a live reference — [momentRef] points to the source moment, enabling
     * tap-through navigation (intertextuality). The photo is loaded from [mediaUri]
     * at render time, not embedded in the document.
     *
     * [width] and [height] are the size of the picture itself, center-cropped to fill it. A
     * [PhotoPresentation.Framed] photo adds paper around the picture and shows [caption] on the paper;
     * a [PhotoPresentation.EdgeToEdge] photo lays the caption over the picture's bottom edge.
     *
     * @param altText what the photo shows, for people who can't see it. It is never drawn.
     * @param takenAt when the photo was taken, which is the day it opens. Null when unknown.
     */
    @Serializable
    @SerialName("photo")
    data class Photo(
        override val id: Uuid,
        val momentRef: Uuid,
        val mediaUri: String,
        override val transform: ElementTransform = ElementTransform(),
        override val zIndex: Int = 0,
        val width: Float = DEFAULT_SIZE,
        val height: Float = DEFAULT_SIZE,
        val presentation: PhotoPresentation = PhotoPresentation.Framed,
        val caption: String = "",
        val altText: String = "",
        val takenAt: Instant? = null,
    ) : CanvasElement {
        companion object {
            const val DEFAULT_SIZE = 200f
        }
    }

    /**
     * Words with a font, color, and size. Lines wrap at [width].
     */
    @Serializable
    @SerialName("text")
    data class Text(
        override val id: Uuid,
        val content: String,
        val fontFamily: String,
        val color: String,
        val fontSize: Float,
        val width: Float = DEFAULT_WIDTH,
        override val transform: ElementTransform = ElementTransform(),
        override val zIndex: Int = 0,
    ) : CanvasElement {
        companion object {
            const val DEFAULT_WIDTH = 280f
        }
    }

    /**
     * A freehand ink stroke drawn by the user.
     *
     * The stroke is defined by a sequence of [points] with pressure data, relative to the transform origin,
     * drawn with the specified [tool], [color], and [strokeWidth].
     */
    @Serializable
    @SerialName("ink")
    data class Ink(
        override val id: Uuid,
        val tool: InkTool,
        val color: String,
        val strokeWidth: Float,
        val points: List<InkPoint>,
        override val transform: ElementTransform = ElementTransform(),
        override val zIndex: Int = 0,
    ) : CanvasElement

    /**
     * A geometric shape element.
     *
     * The shape's bounds are defined by [width] and [height] relative to the
     * transform origin. Shapes can have an optional [fillColor].
     */
    @Serializable
    @SerialName("shape")
    data class Shape(
        override val id: Uuid,
        val shapeKind: ShapeKind,
        val color: String,
        val fillColor: String? = null,
        val strokeWidth: Float,
        val width: Float,
        val height: Float,
        override val transform: ElementTransform = ElementTransform(),
        override val zIndex: Int = 0,
    ) : CanvasElement

    /**
     * A sticker extracted from a photo via on-device segmentation.
     *
     * References a sticker in the user's personal sticker library by [stickerRef].
     * The actual sticker image is loaded at render time.
     */
    @Serializable
    @SerialName("sticker")
    data class Sticker(
        override val id: Uuid,
        val stickerRef: Uuid,
        override val transform: ElementTransform = ElementTransform(),
        override val zIndex: Int = 0,
    ) : CanvasElement
}

/** Returns this element with [transform] in place of its own. */
fun CanvasElement.withTransform(transform: ElementTransform): CanvasElement =
    when (this) {
        is CanvasElement.Photo -> copy(transform = transform)
        is CanvasElement.Text -> copy(transform = transform)
        is CanvasElement.Ink -> copy(transform = transform)
        is CanvasElement.Shape -> copy(transform = transform)
        is CanvasElement.Sticker -> copy(transform = transform)
    }

/**
 * Frames this photo or takes its frame off, keeping the picture itself where it is.
 *
 * Elements turn and scale around their center. The paper is deeper below the picture than above it, so the
 * center moves when the paper comes or goes, along the photo's own turned axis.
 */
fun CanvasElement.Photo.withPresentation(presentation: PhotoPresentation): CanvasElement.Photo {
    if (presentation == this.presentation) return this
    val paper = PhotoPaper.around(width)
    val framedHeight = height + paper.border + paper.caption
    val radians = transform.rotation * PI.toFloat() / 180f
    val drop = (paper.caption - paper.border) / 2 * transform.scaleY
    val dropX = -sin(radians) * drop
    val dropY = cos(radians) * drop
    val moved =
        when (presentation) {
            PhotoPresentation.Framed -> {
                transform.copy(
                    x = transform.x - paper.border + dropX,
                    y = transform.y + height / 2 - framedHeight / 2 + dropY,
                )
            }

            PhotoPresentation.EdgeToEdge -> {
                transform.copy(
                    x = transform.x + paper.border - dropX,
                    y = transform.y + framedHeight / 2 - height / 2 - dropY,
                )
            }
        }
    return copy(presentation = presentation, transform = moved)
}
