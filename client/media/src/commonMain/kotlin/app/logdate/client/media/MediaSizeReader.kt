package app.logdate.client.media

import app.logdate.client.repository.media.MediaPixelSize

/**
 * Reads how large a photo or video is from the start of its file, without decoding the picture.
 *
 * The size is the one the picture is shown at, after any rotation the camera recorded, so a photo
 * held upright is always taller than it is wide.
 */
interface MediaSizeReader {
    /** The size of the photo or video [reference] names, or null when its file can't be read here. */
    suspend fun readSize(
        reference: String,
        isVideo: Boolean,
    ): MediaPixelSize?
}

/** The size of a [width] by [height] picture after a rotation, or null when either is unknown. */
internal fun shownSize(
    width: Int,
    height: Int,
    isTurnedSideways: Boolean,
): MediaPixelSize? =
    when {
        width <= 0 || height <= 0 -> null
        isTurnedSideways -> MediaPixelSize(widthPx = height, heightPx = width)
        else -> MediaPixelSize(widthPx = width, heightPx = height)
    }
