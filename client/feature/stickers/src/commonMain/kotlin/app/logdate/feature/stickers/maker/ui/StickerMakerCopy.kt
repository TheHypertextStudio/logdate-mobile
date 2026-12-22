package app.logdate.feature.stickers.maker.ui

import androidx.compose.runtime.Composable
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.maker.PreparingStep
import app.logdate.feature.stickers.maker.StickerMakerError
import app.logdate.feature.stickers.segmentation.UnavailableReason
import logdate.client.feature.stickers.generated.resources.Res
import logdate.client.feature.stickers.generated.resources.sticker_error_cutout_body
import logdate.client.feature.stickers.generated.resources.sticker_error_cutout_title
import logdate.client.feature.stickers.generated.resources.sticker_error_download_damaged
import logdate.client.feature.stickers.generated.resources.sticker_error_download_no_network
import logdate.client.feature.stickers.generated.resources.sticker_error_download_no_storage
import logdate.client.feature.stickers.generated.resources.sticker_error_download_not_supported
import logdate.client.feature.stickers.generated.resources.sticker_error_download_other
import logdate.client.feature.stickers.generated.resources.sticker_error_download_server
import logdate.client.feature.stickers.generated.resources.sticker_error_download_title
import logdate.client.feature.stickers.generated.resources.sticker_error_import_body
import logdate.client.feature.stickers.generated.resources.sticker_error_import_title
import logdate.client.feature.stickers.generated.resources.sticker_error_model_not_ready_body
import logdate.client.feature.stickers.generated.resources.sticker_error_model_not_ready_title
import logdate.client.feature.stickers.generated.resources.sticker_error_nothing_body
import logdate.client.feature.stickers.generated.resources.sticker_error_nothing_selected_body
import logdate.client.feature.stickers.generated.resources.sticker_error_nothing_selected_title
import logdate.client.feature.stickers.generated.resources.sticker_error_nothing_title
import logdate.client.feature.stickers.generated.resources.sticker_error_photo_unreadable_body
import logdate.client.feature.stickers.generated.resources.sticker_error_photo_unreadable_title
import logdate.client.feature.stickers.generated.resources.sticker_error_play_services_body
import logdate.client.feature.stickers.generated.resources.sticker_error_play_services_title
import logdate.client.feature.stickers.generated.resources.sticker_error_save_body
import logdate.client.feature.stickers.generated.resources.sticker_error_save_title
import logdate.client.feature.stickers.generated.resources.sticker_error_segmentation_body
import logdate.client.feature.stickers.generated.resources.sticker_error_segmentation_title
import logdate.client.feature.stickers.generated.resources.sticker_error_unavailable_install
import logdate.client.feature.stickers.generated.resources.sticker_error_unavailable_platform
import logdate.client.feature.stickers.generated.resources.sticker_error_unavailable_title
import logdate.client.feature.stickers.generated.resources.sticker_maker_adding
import logdate.client.feature.stickers.generated.resources.sticker_maker_cutting
import logdate.client.feature.stickers.generated.resources.sticker_maker_downloading
import logdate.client.feature.stickers.generated.resources.sticker_maker_finding
import logdate.client.feature.stickers.generated.resources.sticker_maker_opening
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StickerMakerError.title(): String = stringResource(titleResource())

@Composable
internal fun StickerMakerError.body(): String = stringResource(bodyResource())

@Composable
internal fun progressLabel(step: PreparingStep): String =
    stringResource(
        when (step) {
            PreparingStep.AddingPhoto -> Res.string.sticker_maker_adding
            PreparingStep.OpeningPhoto -> Res.string.sticker_maker_opening
            is PreparingStep.DownloadingModel -> Res.string.sticker_maker_downloading
            PreparingStep.FindingSubjects -> Res.string.sticker_maker_finding
            PreparingStep.CuttingOut -> Res.string.sticker_maker_cutting
        },
    )

internal fun StickerMakerError.titleResource(): StringResource =
    when (this) {
        StickerMakerError.PhotoUnreadable -> Res.string.sticker_error_photo_unreadable_title
        StickerMakerError.ModelNotReady -> Res.string.sticker_error_model_not_ready_title
        StickerMakerError.PlayServicesMissing -> Res.string.sticker_error_play_services_title
        is StickerMakerError.ModelInstallFailed -> Res.string.sticker_error_download_title
        is StickerMakerError.SegmentationFailed -> Res.string.sticker_error_segmentation_title
        StickerMakerError.NothingDetected -> Res.string.sticker_error_nothing_title
        is StickerMakerError.AutoSubjectsUnavailable -> reason.titleResource()
        StickerMakerError.CutoutFailed -> Res.string.sticker_error_cutout_title
        StickerMakerError.NothingSelected -> Res.string.sticker_error_nothing_selected_title
        StickerMakerError.SaveFailed -> Res.string.sticker_error_save_title
        StickerMakerError.PhotoNotImported -> Res.string.sticker_error_import_title
    }

internal fun StickerMakerError.bodyResource(): StringResource =
    when (this) {
        StickerMakerError.PhotoUnreadable -> Res.string.sticker_error_photo_unreadable_body
        StickerMakerError.ModelNotReady -> Res.string.sticker_error_model_not_ready_body
        StickerMakerError.PlayServicesMissing -> Res.string.sticker_error_play_services_body
        is StickerMakerError.ModelInstallFailed -> status.bodyResource()
        is StickerMakerError.SegmentationFailed -> Res.string.sticker_error_segmentation_body
        StickerMakerError.NothingDetected -> Res.string.sticker_error_nothing_body
        is StickerMakerError.AutoSubjectsUnavailable -> reason.bodyResource()
        StickerMakerError.CutoutFailed -> Res.string.sticker_error_cutout_body
        StickerMakerError.NothingSelected -> Res.string.sticker_error_nothing_selected_body
        StickerMakerError.SaveFailed -> Res.string.sticker_error_save_body
        StickerMakerError.PhotoNotImported -> Res.string.sticker_error_import_body
    }

/** The subject finder's installers never report `AwaitingUpdate` or `CheckFailed`; each takes the nearest message. */
private fun ModelDownloadStatus.Failure.bodyResource(): StringResource =
    when (this) {
        ModelDownloadStatus.NoNetwork -> Res.string.sticker_error_download_no_network
        ModelDownloadStatus.ServerUnavailable -> Res.string.sticker_error_download_server
        ModelDownloadStatus.OutOfStorage -> Res.string.sticker_error_download_no_storage
        ModelDownloadStatus.ArchiveCorrupt, ModelDownloadStatus.AwaitingUpdate -> Res.string.sticker_error_download_damaged
        ModelDownloadStatus.NotSupported -> Res.string.sticker_error_download_not_supported
        ModelDownloadStatus.UnknownError, ModelDownloadStatus.CheckFailed -> Res.string.sticker_error_download_other
    }

/** Missing Play services reads the same whether segmentation reported it or the capabilities did. */
private fun UnavailableReason.titleResource(): StringResource =
    when (this) {
        UnavailableReason.PLAY_SERVICES_MISSING -> Res.string.sticker_error_play_services_title
        UnavailableReason.NOT_SUPPORTED_ON_PLATFORM, UnavailableReason.MODEL_INSTALL_FAILED -> Res.string.sticker_error_unavailable_title
    }

/** Why automatic cut-outs are unavailable, in words. */
internal fun UnavailableReason.bodyResource(): StringResource =
    when (this) {
        UnavailableReason.NOT_SUPPORTED_ON_PLATFORM -> Res.string.sticker_error_unavailable_platform
        UnavailableReason.PLAY_SERVICES_MISSING -> Res.string.sticker_error_play_services_body
        UnavailableReason.MODEL_INSTALL_FAILED -> Res.string.sticker_error_unavailable_install
    }
