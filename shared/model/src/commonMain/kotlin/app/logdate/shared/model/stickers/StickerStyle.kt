package app.logdate.shared.model.stickers

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The backing drawn behind a sticker's artwork in its outline color. */
@Serializable
enum class StickerShape {
    @SerialName("die_cut")
    DIE_CUT,

    @SerialName("circle")
    CIRCLE,

    @SerialName("rounded_square")
    ROUNDED_SQUARE,

    @SerialName("scallop")
    SCALLOP,

    @SerialName("none")
    NONE,
}

/** A surface effect drawn over the sticker. Stored now so styles survive a round trip; drawn from Sticker studio on. */
@Serializable
enum class StickerFinish {
    @SerialName("none")
    NONE,

    @SerialName("glossy")
    GLOSSY,

    @SerialName("holographic")
    HOLOGRAPHIC,

    @SerialName("peeled")
    PEELED,
}

/** A caption printed on the sticker. [fontId] names a bundled font and [color] is `#RRGGBB`. */
@Serializable
data class StickerLabel(
    val text: String,
    val fontId: String,
    val color: String,
)

/**
 * How a sticker looks. The style is data applied when the sticker is drawn, so restyling a sticker
 * changes it everywhere at once.
 *
 * [outlineWidth] is a fraction of the artwork's long edge and [tilt] is in degrees. Every field has a
 * default and [json] ignores unknown keys, so an older app reads a style written by a newer one and
 * draws what it understands.
 */
@Serializable
data class StickerStyle(
    val version: Int = CURRENT_VERSION,
    val shape: StickerShape = StickerShape.DIE_CUT,
    val outlineColor: String = "#FFFFFF",
    val outlineWidth: Float = 0.04f,
    val fillColor: String? = null,
    val shadow: Boolean = true,
    val tilt: Float = -4f,
    val finish: StickerFinish = StickerFinish.NONE,
    val label: StickerLabel? = null,
) {
    companion object {
        const val CURRENT_VERSION: Int = 1
        val Default: StickerStyle = StickerStyle()
        val json: Json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                coerceInputValues = true
            }
    }
}
