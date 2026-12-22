package app.logdate.feature.stickers.segmentation

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.logdate.client.stickerkit.AlphaMask
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.Subject
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer

/**
 * One decoded photo. [createSegmenter] runs on the first detection and yields a segmenter that only this
 * session uses and closes, or the [SegmentationException] saying why none may run yet (Google Play services
 * missing, model not installed). It is asked before any ML Kit call, because running a segmenter whose
 * model is missing makes ML Kit start the download itself.
 */
internal class MlKitSegmentationSession(
    private val bitmap: Bitmap,
    private val createSegmenter: () -> Result<SubjectSegmenter>,
) : SegmentationSession {
    override val width: Int = bitmap.width
    override val height: Int = bitmap.height
    override val preview: ImageBitmap = bitmap.asImageBitmap()

    private val raster: RgbaRaster by lazy { AndroidRasters.toRaster(bitmap) }

    /** Guards [segmenter] and [detected]; held while ML Kit runs, so closing releases them only when it is free. */
    private val mutex = Mutex()

    @Volatile
    private var closed = false
    private var segmenter: SubjectSegmenter? = null
    private var detected: List<SubjectCandidate>? = null

    override suspend fun subjects(): Result<List<SubjectCandidate>> =
        try {
            mutex.withLock { subjectsLocked() }
        } finally {
            if (closed) releaseIfIdle()
        }

    override suspend fun pick(point: NormalizedPoint): Result<AlphaMask?> = subjects().map { it.subjectAt(point)?.mask }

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
            val bytes =
                AndroidRasters.encodeLosslessWebp(composed.raster)
                    ?: return@withContext unexpected("could not encode the sticker artwork")
            Result.success(
                CutoutArtwork(
                    bytes = bytes,
                    mimeType = WEBP_MIME_TYPE,
                    width = composed.raster.width,
                    height = composed.raster.height,
                    mask = composed.mask,
                    sha256 = ArtworkDigest.sha256Hex(bytes),
                ),
            )
        }
    }

    /**
     * Marks the session closed at once. The segmenter and the cache are released here when no detection is
     * running, and by the detection that ends last otherwise, which also drops its result.
     */
    override fun close() {
        closed = true
        releaseIfIdle()
    }

    private suspend fun subjectsLocked(): Result<List<SubjectCandidate>> {
        if (closed) return closedFailure()
        detected?.let { return Result.success(it) }
        val result = detect()
        if (closed) return closedFailure()
        return result.onSuccess { detected = it }
    }

    private fun releaseIfIdle() {
        if (!mutex.tryLock()) return
        try {
            detected = null
            segmenter?.closeQuietly()
            segmenter = null
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun detect(): Result<List<SubjectCandidate>> {
        try {
            val client = readySegmenter().getOrElse { return Result.failure(it) }
            val result = client.process(InputImage.fromBitmap(bitmap, 0)).await()
            return withContext(Dispatchers.Default) { candidates(result.subjects) }
        } catch (error: CancellationException) {
            currentCoroutineContext().ensureActive()
            return detectionFailed(error)
        } catch (error: Exception) {
            return detectionFailed(error)
        }
    }

    private fun readySegmenter(): Result<SubjectSegmenter> {
        segmenter?.let { return Result.success(it) }
        return createSegmenter().onSuccess { segmenter = it }
    }

    private fun detectionFailed(error: Exception): Result<List<SubjectCandidate>> {
        Napier.e("ML Kit subject segmentation failed", error)
        return Result.failure(SegmentationException(MlKitSegmentationMapping.segmentationError(error)))
    }

    private fun candidates(subjects: List<Subject>): Result<List<SubjectCandidate>> {
        val candidates = ArrayList<SubjectCandidate>(subjects.size)
        for ((index, subject) in subjects.withIndex()) {
            val confidences = confidences(index, subject).getOrElse { return Result.failure(it) }
            val mask =
                MlKitSegmentationMapping.subjectMask(
                    confidences = confidences,
                    startX = subject.startX,
                    startY = subject.startY,
                    subjectWidth = subject.width,
                    subjectHeight = subject.height,
                    imageWidth = width,
                    imageHeight = height,
                )
            val bounds = mask.bounds()
            if (bounds == null) {
                Napier.w("ML Kit subject $index has no pixel at 50% confidence, so it is ignored")
                continue
            }
            val score = MlKitSegmentationMapping.subjectScore(confidences, subject.width * subject.height)
            candidates += SubjectCandidate(id = index, mask = mask, bounds = bounds, score = score)
        }
        return Result.success(candidates)
    }

    /**
     * The subject's confidence values, or a failure when ML Kit returned none or a different number than the
     * subject has pixels. A mask of the wrong size cannot be laid out by row, so using it would shift the
     * subject silently.
     */
    private fun confidences(
        index: Int,
        subject: Subject,
    ): Result<FloatBuffer> {
        val confidences =
            subject.confidenceMask
                ?: return unexpected("ML Kit returned subject $index without a confidence mask")
        val expected = subject.width * subject.height
        if (confidences.limit() != expected) {
            return unexpected(
                "ML Kit returned ${confidences.limit()} confidence values for subject $index, " +
                    "which is ${subject.width}x${subject.height} ($expected pixels)",
            )
        }
        return Result.success(confidences)
    }

    private fun <T> unexpected(message: String): Result<T> {
        Napier.e(message)
        return Result.failure(SegmentationException(SegmentationError.Unexpected(message)))
    }

    private fun <T> closedFailure(): Result<T> = Result.failure(SegmentationException(SegmentationError.Unexpected(CLOSED_MESSAGE)))

    private companion object {
        const val WEBP_MIME_TYPE = "image/webp"
        const val CLOSED_MESSAGE = "the sticker session is closed"
    }
}

/** Closes the segmenter; a failure to release it is logged and never reaches the caller. */
internal fun SubjectSegmenter.closeQuietly() {
    try {
        close()
    } catch (error: Exception) {
        Napier.w("Closing the ML Kit subject segmenter failed", error)
    }
}
