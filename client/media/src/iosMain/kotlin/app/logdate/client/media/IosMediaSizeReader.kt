@file:OptIn(ExperimentalForeignApi::class)

package app.logdate.client.media

import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.UIKit.UIImage

/** Reads the size of photos LogDate keeps. Videos and photos still in the photo library stay unknown. */
internal class IosMediaSizeReader(
    private val mediaFiles: MediaFileResolver,
) : MediaSizeReader {
    override suspend fun readSize(
        reference: String,
        isVideo: Boolean,
    ): MediaPixelSize? {
        val path = mediaFiles.filePath(reference)?.takeUnless { isVideo } ?: return null
        return withContext(Dispatchers.IO) {
            // A UIImage already counts the rotation, and its pixels are not decoded until it is drawn.
            UIImage.imageWithContentsOfFile(path)?.size?.useContents {
                shownSize(width.toInt(), height.toInt(), isTurnedSideways = false)
            }
        }
    }
}
