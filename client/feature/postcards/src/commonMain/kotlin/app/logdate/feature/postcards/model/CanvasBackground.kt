package app.logdate.feature.postcards.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * The background fill of a Postcard canvas.
 */
@Serializable
sealed interface CanvasBackground {
    /**
     * A solid color background.
     *
     * @param value Hex color string (e.g., "#FFF5E6").
     */
    @Serializable
    @SerialName("color")
    data class SolidColor(
        val value: String,
    ) : CanvasBackground

    /**
     * A linear gradient background defined by color stops.
     */
    @Serializable
    @SerialName("gradient")
    data class Gradient(
        val stops: List<GradientStop>,
    ) : CanvasBackground

    /**
     * A photo behind everything, cropped to fill.
     *
     * @param paper The color under the photo. It shows while the photo loads and as the photo fades.
     * @param fade How much of [paper] covers the photo, from 0 to 1, so what lies on it stays easy to see.
     */
    @Serializable
    @SerialName("photo")
    data class Photo(
        val mediaUri: String,
        val momentRef: Uuid,
        val altText: String = "",
        val spread: PhotoSpread = PhotoSpread.EACH_SLIDE,
        val paper: String = "#FFFFFF",
        val fade: Float = 0f,
    ) : CanvasBackground
}

/** The plain color of this background, or the one under its photo. Null for a gradient. */
val CanvasBackground.paper: String?
    get() =
        when (this) {
            is CanvasBackground.SolidColor -> value
            is CanvasBackground.Photo -> paper
            is CanvasBackground.Gradient -> null
        }

/** How a background photo covers a carousel. */
@Serializable
enum class PhotoSpread {
    /** The whole photo on every slide. */
    @SerialName("each")
    EACH_SLIDE,

    /** One photo across all the slides, so swiping moves along it. */
    @SerialName("across")
    ACROSS,
}

/**
 * A single stop in a gradient, defining a color at a normalized position.
 *
 * @param color Hex color string.
 * @param position Normalized position along the gradient axis, from 0.0 to 1.0.
 */
@Serializable
data class GradientStop(
    val color: String,
    val position: Float,
)
