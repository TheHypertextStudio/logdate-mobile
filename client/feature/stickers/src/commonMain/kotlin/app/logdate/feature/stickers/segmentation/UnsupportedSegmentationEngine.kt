package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Bound only on desktop, where stickers are displayed but never made; Android and iOS bind their own
 * segmentation engines. Creation entry points stay hidden while [capabilities] offers no creation, so
 * [open] is not reached in practice.
 */
class UnsupportedSegmentationEngine : StickerSegmentationEngine {
    override val engineId: String = ENGINE_ID

    override val capabilities: StateFlow<SegmentationCapabilities> =
        MutableStateFlow(SegmentationCapabilities.None).asStateFlow()

    override fun prepare(): Flow<ModelDownloadStatus> = flowOf(ModelDownloadStatus.NotSupported)

    override suspend fun open(imageUri: String): OpenResult = OpenResult.Failed(SegmentationError.Unexpected(NOT_SUPPORTED))

    companion object {
        const val ENGINE_ID: String = "unsupported"
        private const val NOT_SUPPORTED = "sticker segmentation is not supported on this platform"
    }
}
