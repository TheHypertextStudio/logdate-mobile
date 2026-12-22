package app.logdate.feature.stickers.vision

import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGImageRetain
import platform.CoreVideo.CVPixelBufferRelease
import platform.Foundation.NSError
import platform.Foundation.NSIndexSet
import platform.Foundation.NSMutableIndexSet
import platform.Vision.VNGenerateForegroundInstanceMaskRequest
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNInstanceMaskObservation

/**
 * One run of Vision's foreground instance request (iOS 17, macOS 14) over a [VisionRaster]. The request
 * handler stays with the session because Vision needs it again to scale instance masks to the photo.
 *
 * Vision does not document whether a handler keeps the image it was given, so the session keeps its own
 * reference to the raster's image and releases it in [close]. Closing the raster and closing the session are
 * independent, in either order: the raster stays usable after the session closes, and the session can still
 * generate masks after the raster closes.
 *
 * Vision keeps every mask it generates for the photo, about 4 bytes per pixel each, until the session's
 * handler and observation are freed. [close] drops both so the next garbage collection frees them; close each
 * session once its masks are copied.
 */
class VisionForegroundSession private constructor(
    private val raster: VisionRaster,
    private var image: CGImageRef?,
    private var handler: VNImageRequestHandler?,
    private var observation: VNInstanceMaskObservation?,
    private val labelMap: LabelMap?,
) : AutoCloseable {
    /** Instance labels in ascending order; empty when nothing stands out from the background. */
    val instanceLabels: List<Int> = observation?.allInstances?.toLabels().orEmpty()

    /**
     * The instance under a point given as fractions of the width and height, or null over the background.
     * It reads a copy of Vision's labels, so it keeps working after [close].
     */
    fun labelAt(
        x: Float,
        y: Float,
    ): Int? = labelMap?.labelAt(x, y)?.takeIf { it != 0 }

    /**
     * An 8-bit mask at the raster's size in which [labels] are opaque. Fails with [IllegalArgumentException]
     * when a label is not one of [instanceLabels]; throws [IllegalStateException] after [close].
     */
    fun mask(labels: Set<Int>): Result<ByteArray> {
        val requestHandler = checkNotNull(handler) { "The Vision session is closed" }
        if (labels.isEmpty()) return Result.success(ByteArray(raster.width * raster.height))
        val unknown = labels - instanceLabels.toSet()
        if (unknown.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("$unknown are not instance labels of this photo, which has $instanceLabels"))
        }
        val found = checkNotNull(observation) { "Vision reported instances without an observation" }
        val instances = NSMutableIndexSet()
        labels.forEach { instances.addIndex(it.toULong()) }
        return autoreleasepool {
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                // Returned retained (CF_RETURNS_RETAINED): this session owns the buffer and releases it.
                val buffer =
                    found.generateScaledMaskForImageForInstances(instances, fromRequestHandler = requestHandler, error = error.ptr)
                        ?: return@memScoped Result.failure(visionException(error.value))
                try {
                    PixelBuffers.readAlpha(buffer, raster.width, raster.height)
                } finally {
                    CVPixelBufferRelease(buffer)
                }
            }
        }
    }

    override fun close() {
        handler = null
        observation = null
        image?.let(::CGImageRelease)
        image = null
    }

    companion object {
        /** Runs the request over [raster]; throws [IllegalStateException] when [raster] is closed. */
        fun run(raster: VisionRaster): Result<VisionForegroundSession> {
            check(!raster.isClosed) { "The raster is closed" }
            val image = checkNotNull(CGImageRetain(raster.image)) { "The raster's image could not be retained" }
            val started =
                try {
                    start(raster, image)
                } catch (error: Throwable) {
                    CGImageRelease(image)
                    throw error
                }
            if (started.isFailure) CGImageRelease(image)
            return started
        }

        /** Takes over the caller's reference to [image] only when it returns a session. */
        private fun start(
            raster: VisionRaster,
            image: CGImageRef,
        ): Result<VisionForegroundSession> =
            autoreleasepool {
                memScoped {
                    val handler = VNImageRequestHandler(cGImage = image, options = emptyMap<Any?, Any>())
                    val request = VNGenerateForegroundInstanceMaskRequest()
                    val error = alloc<ObjCObjectVar<NSError?>>()
                    if (!handler.performRequests(listOf(request), error = error.ptr)) {
                        return@memScoped Result.failure(visionException(error.value))
                    }
                    val observation = request.results?.firstOrNull() as? VNInstanceMaskObservation
                    // instanceMask is not retained for the caller (CF_RETURNS_NOT_RETAINED); it is copied, never released.
                    val labels =
                        observation?.instanceMask?.let { PixelBuffers.readLabels(it) }?.getOrElse {
                            return@memScoped Result.failure(it)
                        }
                    Result.success(VisionForegroundSession(raster, image, handler, observation, labels))
                }
            }
    }
}

private fun NSIndexSet.toLabels(): List<Int> {
    val labels = mutableListOf<Int>()
    enumerateIndexesUsingBlock { index, _ -> labels += index.toInt() }
    return labels
}

internal fun visionException(error: NSError?): VisionException =
    VisionException(
        code = error?.code ?: -1L,
        message = error?.localizedDescription ?: "Apple Vision failed without an error",
    )
