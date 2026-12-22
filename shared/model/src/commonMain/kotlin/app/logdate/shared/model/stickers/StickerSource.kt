package app.logdate.shared.model.stickers

import app.logdate.util.UuidSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

/**
 * What a sticker's artwork was made from, so the sticker can be edited again and can open the moment
 * it came from. Text, emoji and drawing sources arrive with Sticker studio.
 */
@Serializable
sealed interface StickerSource {
    /**
     * A subject cut out of a photo or a video frame.
     *
     * [mediaRef] is the source file and [noteId] the note it belongs to, when there is one. [frameMs]
     * is the video frame. [engine] is the segmentation that produced the mask:
     * `"mlkit-subject-segmentation"`, `"apple-vision-foreground-instance"`, `"manual"` (lasso or brush
     * only) or `"import"` (an image that was already transparent).
     */
    @Serializable
    @SerialName("cutout")
    data class Cutout(
        val mediaRef: String,
        @Serializable(with = UuidSerializer::class)
        val noteId: Uuid? = null,
        val frameMs: Long? = null,
        val engine: String,
    ) : StickerSource
}
