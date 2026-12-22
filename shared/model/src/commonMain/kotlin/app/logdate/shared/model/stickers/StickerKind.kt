package app.logdate.shared.model.stickers

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a sticker's artwork is. Only cut-outs are made today; the others arrive with Sticker studio. */
@Serializable
enum class StickerKind {
    @SerialName("cutout")
    CUTOUT,

    @SerialName("text")
    TEXT,

    @SerialName("emoji")
    EMOJI,

    @SerialName("drawing")
    DRAWING,
}
