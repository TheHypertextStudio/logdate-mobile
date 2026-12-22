package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.vision.VisionForegroundSession
import app.logdate.feature.stickers.vision.VisionImageLoader
import app.logdate.feature.stickers.vision.VisionRaster
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import platform.Foundation.NSProcessInfo

/**
 * Subject segmentation with Apple Vision's foreground instance request (iOS 17). The model ships with
 * iOS, so [prepare] downloads nothing. Vision cannot run this request in the iOS Simulator, where only
 * the lasso and brush are offered. Tap or scribble on anything is never offered on iOS.
 *
 * [mediaFilePath] is `MediaFileResolver::filePath`; [readMedia] reads what the resolver cannot place
 * on disk, such as a Photos asset, through `MediaManager.readMedia`. [releaseRaster] releases each decoded
 * photo: when its session closes, or straight away when the caller is cancelled before the photo reaches it.
 */
class VisionSegmentationEngine internal constructor(
    private val mediaFilePath: (String) -> String?,
    private val readMedia: suspend (String) -> ByteArray,
    private val visionRuns: Boolean,
    private val releaseRaster: (VisionRaster) -> Unit = VisionRaster::close,
) : StickerSegmentationEngine {
    constructor(
        mediaFilePath: (String) -> String?,
        readMedia: suspend (String) -> ByteArray,
    ) : this(mediaFilePath, readMedia, visionRuns = !isRunningInSimulator())

    override val engineId: String = ENGINE_ID

    override val capabilities: StateFlow<SegmentationCapabilities> =
        MutableStateFlow(visionCapabilities(visionRuns)).asStateFlow()

    override fun prepare(): Flow<ModelDownloadStatus> =
        flowOf(if (visionRuns) ModelDownloadStatus.Completed else ModelDownloadStatus.NotSupported)

    override suspend fun open(imageUri: String): OpenResult {
        val raster = decodeInBackground(imageUri) ?: return OpenResult.Failed(SegmentationError.DecodeFailed)
        return OpenResult.Opened(
            VisionSegmentationSession(
                raster = RgbaRaster(raster.width, raster.height, raster.rgba),
                findInstances = { findInstances(raster) },
                onClose = { releaseRaster(raster) },
            ),
        )
    }

    /**
     * Decodes on [Dispatchers.Default]. When the caller is cancelled by the time decoding ends, `withContext`
     * discards the photo and throws, so the photo is released here instead of leaking its image.
     */
    private suspend fun decodeInBackground(imageUri: String): VisionRaster? {
        var decoded: VisionRaster? = null
        try {
            return withContext(Dispatchers.Default) {
                decode(imageLocation(imageUri, mediaFilePath)).also { decoded = it }
            }
        } catch (cancellation: CancellationException) {
            decoded?.let(releaseRaster)
            throw cancellation
        }
    }

    private suspend fun decode(location: ImageLocation): VisionRaster? =
        when (location) {
            is ImageLocation.LocalFile -> {
                VisionImageLoader.load(location.path)
            }

            is ImageLocation.External -> {
                readExternal(location.uri)?.let { VisionImageLoader.decode(it) }
            }

            is ImageLocation.Unresolvable -> {
                Napier.e("The stored photo reference ${location.reference} cannot be resolved to a file")
                null
            }
        }

    private suspend fun readExternal(uri: String): ByteArray? =
        try {
            readMedia(uri)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Napier.e("Reading a photo for segmentation failed", error)
            null
        }

    private fun findInstances(raster: VisionRaster): Result<ForegroundInstances> {
        if (!visionRuns) return Result.failure(SegmentationException(SegmentationError.Unexpected(SIMULATOR_MESSAGE)))
        return VisionForegroundSession.run(raster).map { VisionForegroundInstances(it, raster.width, raster.height) }
    }

    companion object {
        const val ENGINE_ID: String = "apple-vision-foreground-instance"
        private const val SIMULATOR_MESSAGE = "Apple Vision subject detection does not run in the iOS Simulator"
    }
}

internal fun visionCapabilities(visionRuns: Boolean): SegmentationCapabilities {
    val notSupported = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)
    val subjects = if (visionRuns) Capability.Available else notSupported
    return SegmentationCapabilities(autoSubjects = subjects, pickSubject = subjects, promptAnything = notSupported)
}

internal fun isRunningInSimulator(): Boolean = NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] != null
