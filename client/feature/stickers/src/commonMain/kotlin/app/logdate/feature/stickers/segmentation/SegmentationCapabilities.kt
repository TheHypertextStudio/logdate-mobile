package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus

/** Why a segmentation tool is not offered on this device. */
enum class UnavailableReason { NOT_SUPPORTED_ON_PLATFORM, PLAY_SERVICES_MISSING, MODEL_INSTALL_FAILED }

/** Whether one segmentation tool can be offered right now. The UI shows a tool only when it is [Available]. */
sealed interface Capability {
    data object Available : Capability

    /** A model of [bytes] (null when the size is unknown) has to be downloaded first. */
    data class NeedsDownload(
        val bytes: Long?,
    ) : Capability

    /** The model is being checked for or installed. */
    data class Preparing(
        val status: ModelDownloadStatus,
    ) : Capability

    data class Unavailable(
        val reason: UnavailableReason,
    ) : Capability
}

/** The tools the sticker maker can offer on this device. */
data class SegmentationCapabilities(
    val autoSubjects: Capability,
    val pickSubject: Capability,
    val promptAnything: Capability,
    /** Lasso and brush need no model, so this is false only where creation is not offered (desktop, Wear). */
    val canCreate: Boolean = true,
) {
    companion object {
        val None: SegmentationCapabilities =
            SegmentationCapabilities(
                autoSubjects = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                pickSubject = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                canCreate = false,
            )
    }
}
