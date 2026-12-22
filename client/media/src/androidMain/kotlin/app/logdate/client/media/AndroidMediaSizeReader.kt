package app.logdate.client.media

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.media.MediaPixelSize
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Reads sizes of LogDate's own files and of anything the phone's gallery lets the app open. */
internal class AndroidMediaSizeReader(
    private val context: Context,
    private val mediaFiles: MediaFileResolver,
) : MediaSizeReader {
    override suspend fun readSize(
        reference: String,
        isVideo: Boolean,
    ): MediaPixelSize? =
        withContext(Dispatchers.IO) {
            val uri = mediaFiles.filePath(reference)?.let { Uri.fromFile(File(it)) } ?: Uri.parse(reference)
            try {
                if (isVideo) readVideo(uri) else readPhoto(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.w("Couldn't read how large a photo or video is", e)
                null
            }
        }

    private fun readPhoto(uri: Uri): MediaPixelSize? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        val rotation = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        return shownSize(bounds.outWidth, bounds.outHeight, isTurnedSideways = rotation.isSideways())
    }

    private fun readVideo(uri: Uri): MediaPixelSize? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)

            fun number(key: Int): Int = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
            shownSize(
                width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                isTurnedSideways = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).isSideways(),
            )
        } finally {
            retriever.release()
        }
    }

    private fun Int.isSideways(): Boolean = this % HALF_TURN != 0

    private companion object {
        const val HALF_TURN = 180
    }
}
