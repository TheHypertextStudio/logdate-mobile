package app.logdate.feature.stickers.maker

import app.logdate.feature.stickers.segmentation.SegmentationError
import app.logdate.feature.stickers.segmentation.SegmentationException

internal fun SegmentationError.toMakerError(): StickerMakerError =
    when (this) {
        SegmentationError.ModelNotReady -> StickerMakerError.ModelNotReady
        SegmentationError.PlayServicesMissing -> StickerMakerError.PlayServicesMissing
        SegmentationError.DecodeFailed -> StickerMakerError.PhotoUnreadable
        is SegmentationError.Unexpected -> StickerMakerError.SegmentationFailed(message)
    }

/** Whether asking again can succeed: a model that is still installing can; a missing Play services or an unreadable photo cannot. */
internal val SegmentationError.isRetryable: Boolean
    get() =
        when (this) {
            SegmentationError.ModelNotReady, is SegmentationError.Unexpected -> true
            SegmentationError.PlayServicesMissing, SegmentationError.DecodeFailed -> false
        }

internal fun Throwable.toSegmentationError(): SegmentationError =
    (this as? SegmentationException)?.error ?: SegmentationError.Unexpected(message ?: this::class.simpleName ?: "Unknown failure")
