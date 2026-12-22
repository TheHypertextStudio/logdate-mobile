package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Finds and cuts out subjects in photos. One implementation is bound per platform. */
interface StickerSegmentationEngine {
    /** Written to `StickerSource.Cutout.engine` for stickers this engine produced. */
    val engineId: String

    val capabilities: StateFlow<SegmentationCapabilities>

    /**
     * Makes the model ready, installing it when needed. Cold: every collection checks again, so the UI
     * collects it when a sticker entry point first shows, and again to retry after a failure. Ends with
     * [ModelDownloadStatus.Completed] or a [ModelDownloadStatus.Failure].
     */
    fun prepare(): Flow<ModelDownloadStatus>

    suspend fun open(imageUri: String): OpenResult
}
