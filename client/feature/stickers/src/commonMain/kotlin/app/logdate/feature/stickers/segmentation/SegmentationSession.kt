package app.logdate.feature.stickers.segmentation

import androidx.compose.ui.graphics.ImageBitmap
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.MaskBounds

/** A point in an image as fractions of its width ([x]) and height ([y]), 0..1 from the top-left corner. */
data class NormalizedPoint(
    val x: Float,
    val y: Float,
)

/**
 * A tap or scribble on anything, for engines that offer [SegmentationCapabilities.promptAnything].
 *
 * Restore `sealed` once the prompt picker instantiates [Point] and [Scribble]; SearchDeadCode 0.21.0 cannot suppress DC008.
 */
interface SegmentationPrompt {
    data class Point(
        val point: NormalizedPoint,
    ) : SegmentationPrompt

    data class Scribble(
        val points: List<NormalizedPoint>,
    ) : SegmentationPrompt
}

/** One detected subject. [mask] has the session's full size; [score] is the engine's confidence, 0..1. */
data class SubjectCandidate(
    val id: Int,
    val mask: AlphaMask,
    val bounds: MaskBounds,
    val score: Float,
)

/**
 * Encoded sticker artwork: alpha-trimmed, sRGB, long edge at most the requested size. [mask] has the
 * artwork's size, so its edges can be refined and outlined later. [sha256] is the lowercase hex digest of [bytes].
 */
class CutoutArtwork(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val mask: AlphaMask,
    val sha256: String,
)

/**
 * One image open for segmentation, decoded once (orientation applied, sRGB, long edge at most 1536 px).
 * Every mask a session returns or accepts is [width] by [height].
 *
 * Every operation that can fail returns a [Result] whose failure is a [SegmentationException]. A success
 * holding null means the operation ran and found nothing, so a caller never has to read a failure as
 * "nothing here". After [close], every operation fails with [SegmentationError.Unexpected].
 */
interface SegmentationSession : AutoCloseable {
    val width: Int
    val height: Int
    val preview: ImageBitmap

    /** Detected subjects. An empty list means nothing was detected; a failure carries a [SegmentationException]. */
    suspend fun subjects(): Result<List<SubjectCandidate>>

    /** The subject under a tap: its mask, or null when there is none. */
    suspend fun pick(point: NormalizedPoint): Result<AlphaMask?>

    /**
     * The region a tap or scribble selects: its mask, or null when it selects nothing, which is always the case
     * on engines without [SegmentationCapabilities.promptAnything].
     */
    suspend fun prompt(prompt: SegmentationPrompt): Result<AlphaMask?>

    /** The cut-out for [mask], or null when the mask selects nothing. A failure means the artwork could not be made. */
    suspend fun renderCutout(
        mask: AlphaMask,
        maxLongEdgePx: Int = 1024,
    ): Result<CutoutArtwork?>
}
