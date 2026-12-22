package app.logdate.feature.stickers.segmentation

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.feature.stickers.vision.VisionException
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * What a session needs from one Vision run: the instances found, the one under a point, and their masks.
 * [close] releases the Vision state behind [mask], including every mask it has generated; [labels] and
 * [labelAt] keep working after it.
 */
internal interface ForegroundInstances : AutoCloseable {
    val labels: List<Int>

    fun labelAt(point: NormalizedPoint): Int?

    fun mask(labels: Set<Int>): Result<AlphaMask>
}

/**
 * One decoded photo. Vision runs on the first [subjects] or [pick], and on later calls until a run succeeds;
 * only a successful run is kept. Each run's instances are released as soon as their masks are copied, whether
 * the copy succeeds or fails.
 *
 * Closing marks the session closed at once. [onClose] releases the decoded image once: straight away when no
 * detection is running, otherwise when the last running one ends, after Vision is released.
 */
internal class VisionSegmentationSession(
    private val raster: RgbaRaster,
    private val findInstances: () -> Result<ForegroundInstances>,
    private val onClose: () -> Unit = {},
) : SegmentationSession {
    override val width: Int = raster.width
    override val height: Int = raster.height
    override val preview: ImageBitmap by lazy { SkiaRasters.toImageBitmap(raster) }

    /** Guards [detection] and [released]; held while Vision runs. */
    private val mutex = Mutex()

    @Volatile
    private var closed = false
    private var released = false
    private var detection: Detection? = null

    override suspend fun subjects(): Result<List<SubjectCandidate>> =
        try {
            mutex.withLock { detectionLocked().map { it.candidates } }
        } finally {
            if (closed) releaseIfIdle()
        }

    override suspend fun pick(point: NormalizedPoint): Result<AlphaMask?> =
        try {
            mutex.withLock { detectionLocked().map { it.maskAt(point) } }
        } finally {
            if (closed) releaseIfIdle()
        }

    override suspend fun prompt(prompt: SegmentationPrompt): Result<AlphaMask?> {
        if (closed) return closedFailure()
        return Result.success(null)
    }

    override suspend fun renderCutout(
        mask: AlphaMask,
        maxLongEdgePx: Int,
    ): Result<CutoutArtwork?> {
        if (closed) return closedFailure()
        return withContext(Dispatchers.Default) {
            val composed = CutoutComposer.compose(raster, mask, maxLongEdgePx) ?: return@withContext Result.success(null)
            val bytes = SkiaRasters.encodePng(composed.raster) ?: return@withContext unexpected("could not encode the sticker artwork")
            Result.success(
                CutoutArtwork(
                    bytes = bytes,
                    mimeType = PNG_MIME_TYPE,
                    width = composed.raster.width,
                    height = composed.raster.height,
                    mask = composed.mask,
                    sha256 = ArtworkDigest.sha256Hex(bytes),
                ),
            )
        }
    }

    override fun close() {
        closed = true
        releaseIfIdle()
    }

    private suspend fun detectionLocked(): Result<Detection> {
        if (closed) return closedFailure()
        detection?.let { return Result.success(it) }
        // The first Vision request after a cold start loads its model, which can take seconds.
        val result = withContext(Dispatchers.Default) { detect() }
        if (closed) return closedFailure()
        return result.onSuccess { detection = it }
    }

    private fun releaseIfIdle() {
        if (!mutex.tryLock()) return
        try {
            detection = null
            if (released) return
            released = true
            onClose()
        } finally {
            mutex.unlock()
        }
    }

    private fun <T> unexpected(message: String): Result<T> {
        Napier.e(message)
        return Result.failure(SegmentationException(SegmentationError.Unexpected(message)))
    }

    private fun <T> closedFailure(): Result<T> = Result.failure(SegmentationException(SegmentationError.Unexpected(CLOSED_MESSAGE)))

    private fun detect(): Result<Detection> {
        val result =
            try {
                findInstances().fold(onSuccess = ::copySubjects, onFailure = { Result.failure(it) })
            } catch (error: Exception) {
                Result.failure(error)
            }
        val error = result.exceptionOrNull() ?: return result
        Napier.e("Apple Vision subject detection failed", error)
        return Result.failure(error.toSegmentationException())
    }

    /** Copies every instance's mask, then closes [found] whether or not each copy succeeded. */
    private fun copySubjects(found: ForegroundInstances): Result<Detection> =
        found.use {
            val candidates = mutableListOf<SubjectCandidate>()
            for (label in found.labels) {
                val mask = found.mask(setOf(label)).getOrElse { return Result.failure(it) }
                val bounds = mask.bounds() ?: continue
                candidates += SubjectCandidate(id = label, mask = mask, bounds = bounds, score = VISION_SUBJECT_SCORE)
            }
            Result.success(Detection(candidates, found))
        }

    /** Subjects copied out of Vision; [instances] is already closed and answers only [ForegroundInstances.labelAt]. */
    private class Detection(
        val candidates: List<SubjectCandidate>,
        private val instances: ForegroundInstances,
    ) {
        fun maskAt(point: NormalizedPoint): AlphaMask? {
            val label = instances.labelAt(point) ?: return null
            return candidates.firstOrNull { it.id == label }?.mask
        }
    }

    private companion object {
        const val PNG_MIME_TYPE = "image/png"
        const val CLOSED_MESSAGE = "the sticker session is closed"

        /** Vision reports no per-instance confidence, so every instance it returns counts as certain. */
        const val VISION_SUBJECT_SCORE = 1f
    }
}

private fun Throwable.toSegmentationException(): SegmentationException =
    when (this) {
        is SegmentationException -> this
        is VisionException -> SegmentationException(SegmentationError.Unexpected("Apple Vision error $code: $message"))
        else -> SegmentationException(SegmentationError.Unexpected(message ?: "Apple Vision failed"))
    }
