package app.logdate.feature.print.card

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.product.PrintArea
import kotlinx.serialization.Serializable
import kotlin.math.max

/**
 * The two ways a picture sits on a card, the same two as everywhere else in LogDate: [Framed] has a
 * paper border with the caption on the paper, [EdgeToEdge] fills the card with the caption over it.
 */
@Serializable
enum class FrontStyle { Framed, EdgeToEdge }

/**
 * Which part of a picture shows through its frame.
 *
 * @property zoom 1 is the smallest the picture can be and still fill the frame.
 * @property x Where the picture sits sideways: -1 shows its right end, 1 its left end, 0 the middle.
 * @property y The same up and down: -1 shows its bottom end, 1 its top end.
 */
@Serializable
data class PhotoPlacement(
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
) {
    /** Where the whole picture lands, on a page where it shows through [frame]. */
    fun pictureArea(
        frame: PrintArea,
        aspectRatio: Float,
    ): PrintArea {
        val width = max(frame.width, frame.height * aspectRatio) * zoom
        val height = width / aspectRatio
        return PrintArea(
            left = frame.left - (width - frame.width) / 2 * (1 - x),
            top = frame.top - (height - frame.height) / 2 * (1 - y),
            width = width,
            height = height,
        )
    }

    /** This placement after the picture is dragged by [dx] and [dy] inches and scaled by [zoomChange]. */
    fun moved(
        dx: Float,
        dy: Float,
        zoomChange: Float,
        frame: PrintArea,
        aspectRatio: Float,
    ): PhotoPlacement {
        val before = pictureArea(frame, aspectRatio)
        val zoomed = copy(zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM))
        val after = zoomed.pictureArea(frame, aspectRatio)
        val scale = after.width / before.width
        // Zooming keeps whatever was in the middle of the frame in the middle.
        val centerX = frame.left + frame.width / 2
        val centerY = frame.top + frame.height / 2
        val left = centerX - (centerX - before.left) * scale + dx
        val top = centerY - (centerY - before.top) * scale + dy
        return zoomed.copy(
            x = position(frame.left - left, after.width - frame.width),
            y = position(frame.top - top, after.height - frame.height),
        )
    }

    /** Turns how much is hidden before the frame into -1..1, or 0 when nothing is hidden. */
    private fun position(
        hiddenBefore: Float,
        hidden: Float,
    ): Float = if (hidden < SMALLEST_HIDDEN) 0f else (1 - hiddenBefore / (hidden / 2)).coerceIn(-1f, 1f)

    companion object {
        const val MAX_ZOOM = 2.5f
        private const val SMALLEST_HIDDEN = 0.001f
    }
}

/** What the message looks like it was written with. */
@Serializable
enum class MessageStyle { Handwritten, Typed }

/**
 * Everything someone decides about a card before sending it.
 *
 * @property isFinished Whether the picture is a whole card front already, such as a postcard made on
 *   the canvas. It is printed as it is, with no caption or frame of its own.
 */
@Serializable
data class PostcardDraft(
    val photoUri: String,
    val style: FrontStyle = FrontStyle.EdgeToEdge,
    val placement: PhotoPlacement = PhotoPlacement(),
    val caption: String = "",
    val message: String = "",
    val messageStyle: MessageStyle = MessageStyle.Handwritten,
    val isFinished: Boolean = false,
    val recipients: List<MailingAddress> = emptyList(),
) {
    companion object {
        const val CAPTION_MAX = 60

        /** More than fits at the smallest size, so the card is what stops a message, not this. */
        const val MESSAGE_MAX = 1_000
        const val RECIPIENTS_MAX = 10
    }
}
