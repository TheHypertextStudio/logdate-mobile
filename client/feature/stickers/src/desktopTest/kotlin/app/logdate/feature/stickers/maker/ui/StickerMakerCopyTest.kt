package app.logdate.feature.stickers.maker.ui

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.maker.StickerMakerError
import app.logdate.feature.stickers.segmentation.UnavailableReason
import kotlin.test.Test
import kotlin.test.assertEquals

class StickerMakerCopyTest {
    private val downloadFailures =
        listOf(
            ModelDownloadStatus.NoNetwork,
            ModelDownloadStatus.ServerUnavailable,
            ModelDownloadStatus.OutOfStorage,
            ModelDownloadStatus.ArchiveCorrupt,
            ModelDownloadStatus.NotSupported,
            ModelDownloadStatus.UnknownError,
        )

    /** One error per cause: Play services missing is reported both ways and counted once, below. */
    private val everyCause: List<StickerMakerError> =
        listOf(
            StickerMakerError.PhotoUnreadable,
            StickerMakerError.ModelNotReady,
            StickerMakerError.PlayServicesMissing,
            StickerMakerError.SegmentationFailed("model crashed"),
            StickerMakerError.NothingDetected,
            StickerMakerError.CutoutFailed,
            StickerMakerError.NothingSelected,
            StickerMakerError.SaveFailed,
            StickerMakerError.PhotoNotImported,
        ) +
            downloadFailures.map(StickerMakerError::ModelInstallFailed) +
            (UnavailableReason.entries - UnavailableReason.PLAY_SERVICES_MISSING).map(StickerMakerError::AutoSubjectsUnavailable)

    private fun StickerMakerError.message() = titleResource().key to bodyResource().key

    @Test
    fun `different causes never share a message`() {
        val messages = everyCause.map { it.message() }

        assertEquals(messages.size, messages.toSet().size, "each cause's title and body: $messages")
    }

    @Test
    fun `missing Play services reads the same however it is found`() {
        assertEquals(
            StickerMakerError.PlayServicesMissing.message(),
            StickerMakerError.AutoSubjectsUnavailable(UnavailableReason.PLAY_SERVICES_MISSING).message(),
        )
    }
}
