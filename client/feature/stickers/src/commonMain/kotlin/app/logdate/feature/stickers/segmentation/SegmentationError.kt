package app.logdate.feature.stickers.segmentation

/** Why segmentation failed. Each case leads to its own message and way forward. */
sealed interface SegmentationError {
    /** The on-device model is not installed yet. */
    data object ModelNotReady : SegmentationError

    /** Google Play services, which provides the Android model, is missing, disabled or out of date. */
    data object PlayServicesMissing : SegmentationError

    /** The image could not be read or decoded. */
    data object DecodeFailed : SegmentationError

    data class Unexpected(
        val message: String,
    ) : SegmentationError
}

/** Carries a [SegmentationError] inside a [Result] failure. */
class SegmentationException(
    val error: SegmentationError,
) : Exception() {
    override val message: String
        get() =
            when (error) {
                is SegmentationError.Unexpected -> "Unexpected: ${error.message}"
                else -> error::class.simpleName ?: error.toString()
            }
}

sealed interface OpenResult {
    data class Opened(
        val session: SegmentationSession,
    ) : OpenResult

    data class Failed(
        val error: SegmentationError,
    ) : OpenResult
}
