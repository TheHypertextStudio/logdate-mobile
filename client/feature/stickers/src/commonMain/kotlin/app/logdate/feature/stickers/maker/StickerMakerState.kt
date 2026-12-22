package app.logdate.feature.stickers.maker

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.feature.stickers.segmentation.UnavailableReason
import app.logdate.shared.model.stickers.StickerStyle
import kotlin.uuid.Uuid

/** Where one visit to the sticker maker is, from choosing a photo to a saved sticker. */
sealed interface StickerMakerState {
    /** No photo yet: Choose photo, where the platform has a photo picker. */
    data object Start : StickerMakerState

    data class Preparing(
        val step: PreparingStep,
    ) : StickerMakerState

    /**
     * The cut-out and its look, drawn from memory: [bitmap] is the decoded artwork and [outline]
     * its die-cut border at [style]'s width. Nothing is written until the sticker is saved.
     */
    data class Styling(
        val bitmap: ImageBitmap,
        val outline: StickerOutline,
        val style: StickerStyle,
    ) : StickerMakerState

    data class Saving(
        val bitmap: ImageBitmap,
        val outline: StickerOutline,
        val style: StickerStyle,
    ) : StickerMakerState

    data class Saved(
        val stickerId: Uuid,
        val bitmap: ImageBitmap,
        val outline: StickerOutline,
        val style: StickerStyle,
    ) : StickerMakerState

    data class Failed(
        val error: StickerMakerError,
        val canRetry: Boolean,
    ) : StickerMakerState
}

sealed interface PreparingStep {
    /** A photo the system picker handed over is being copied into LogDate's media. */
    data object AddingPhoto : PreparingStep

    data object OpeningPhoto : PreparingStep

    /** [fraction] is null while the size of the download is not known. */
    data class DownloadingModel(
        val fraction: Float?,
    ) : PreparingStep

    data object FindingSubjects : PreparingStep

    data object CuttingOut : PreparingStep
}

/** What went wrong, specifically enough for the screen to name it and offer the right next step. */
sealed interface StickerMakerError {
    data object PhotoUnreadable : StickerMakerError

    data object ModelNotReady : StickerMakerError

    data object PlayServicesMissing : StickerMakerError

    data class ModelInstallFailed(
        val status: ModelDownloadStatus.Failure,
    ) : StickerMakerError

    data class SegmentationFailed(
        val message: String,
    ) : StickerMakerError

    data object NothingDetected : StickerMakerError

    data class AutoSubjectsUnavailable(
        val reason: UnavailableReason,
    ) : StickerMakerError

    /** The cut-out could not be made or shown; trying again can work. */
    data object CutoutFailed : StickerMakerError

    /** The cut-out of the chosen subjects covers no part of the photo, so there is nothing to make a sticker from. */
    data object NothingSelected : StickerMakerError

    data object SaveFailed : StickerMakerError

    data object PhotoNotImported : StickerMakerError
}
