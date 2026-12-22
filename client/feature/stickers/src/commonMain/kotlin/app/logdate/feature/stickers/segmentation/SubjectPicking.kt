package app.logdate.feature.stickers.segmentation

import kotlin.math.floor

/** The alpha a subject's mask needs under a tap for the tap to pick it (50%). */
internal const val PICK_THRESHOLD: Int = 128

internal data class PixelPoint(
    val x: Int,
    val y: Int,
)

/** The pixel a normalized point falls in, clamped to the image. */
internal fun NormalizedPoint.toPixel(
    width: Int,
    height: Int,
): PixelPoint =
    PixelPoint(
        x = floor(x.toDouble() * width).toInt().coerceIn(0, width - 1),
        y = floor(y.toDouble() * height).toInt().coerceIn(0, height - 1),
    )

/** The subject with the strongest mask under [point], when that mask reaches [PICK_THRESHOLD]. */
internal fun List<SubjectCandidate>.subjectAt(point: NormalizedPoint): SubjectCandidate? {
    var best: SubjectCandidate? = null
    var bestAlpha = PICK_THRESHOLD - 1
    for (candidate in this) {
        val pixel = point.toPixel(candidate.mask.width, candidate.mask.height)
        val alpha = candidate.mask[pixel.x, pixel.y]
        if (alpha <= bestAlpha) continue
        best = candidate
        bestAlpha = alpha
    }
    return best
}
