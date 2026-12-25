package app.logdate.client.image

import android.graphics.Bitmap
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.decode.ContentMetadata
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.Dimension
import coil3.video.videoFrameIndex
import coil3.video.videoFrameMicros
import coil3.video.videoFramePercent
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import okio.buffer

/**
 * Keeps the small pictures drawn for grids, so a photo or video on the device is read in full only once.
 *
 * Coil's own disk cache holds downloads, never the result of decoding a file already on the device.
 * Without this, every launch decodes each full-size photo, and seeks into each video, to fill the Library.
 *
 * Register it before the decoders it stands in front of. Larger requests go straight to them. An entry
 * is named by the file, its length and the requested size, so an edited photo gets a new one, and
 * [thumbnails] drops the least recently used when it is full.
 */
internal class StoredThumbnailDecoderFactory(
    private val thumbnails: DiskCache,
) : Decoder.Factory {
    override fun create(
        result: SourceFetchResult,
        options: Options,
        imageLoader: ImageLoader,
    ): Decoder? {
        val key = thumbnailKey(result.source, options) ?: return null
        val next = imageLoader.components.decoderFactories.indexOf(this) + 1
        val original = imageLoader.components.newDecoder(result, options, imageLoader, next)?.first ?: return null
        return Decoder {
            readStored(key, options, imageLoader, next)
                ?: original.decode()?.also { decoded ->
                    if (options.diskCachePolicy.writeEnabled) {
                        store(key, decoded, isVideo = result.mimeType.isVideo())
                    }
                }
        }
    }

    private suspend fun readStored(
        key: String,
        options: Options,
        imageLoader: ImageLoader,
        next: Int,
    ): DecodeResult? {
        if (!options.diskCachePolicy.readEnabled) return null
        val snapshot = thumbnails.openSnapshot(key) ?: return null
        val decoded =
            snapshot.use {
                try {
                    val stored = SourceFetchResult(ImageSource(snapshot.data, thumbnails.fileSystem), STORED_MIME_TYPE, DataSource.DISK)
                    stored.source.use {
                        imageLoader.components
                            .newDecoder(stored, options, imageLoader, next)
                            ?.first
                            ?.decode()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Napier.w("Couldn't read a stored thumbnail", e)
                    null
                }
            }
        if (decoded == null) thumbnails.remove(key)
        // The file on the device is larger than this copy, so a bigger view must not reuse it.
        return decoded?.let { DecodeResult(it.image, isSampled = true) }
    }

    private fun store(
        key: String,
        decoded: DecodeResult,
        isVideo: Boolean,
    ) {
        // A photo already at tile size costs no more to decode than a stored copy would.
        if (!decoded.isSampled && !isVideo) return
        val bitmap = (decoded.image as? BitmapImage)?.bitmap ?: return
        val editor = thumbnails.openEditor(key) ?: return
        try {
            thumbnails.fileSystem.sink(editor.data).buffer().use { sink ->
                check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, STORED_QUALITY, sink.outputStream()))
            }
            editor.commit()
        } catch (e: Exception) {
            Napier.w("Couldn't store a thumbnail", e)
            editor.abort()
        }
    }

    private fun thumbnailKey(
        source: ImageSource,
        options: Options,
    ): String? {
        val width = (options.size.width as? Dimension.Pixels)?.px ?: return null
        val height = (options.size.height as? Dimension.Pixels)?.px ?: return null
        if (maxOf(width, height) > MAX_THUMBNAIL_PX) return null
        // A request for a particular moment of a video is not the grid's picture of it.
        if (options.videoFrameIndex >= 0 || options.videoFrameMicros >= 0 || options.videoFramePercent >= 0) return null
        val file = fileIdentity(source) ?: return null
        return "$file|${width}x$height|${options.scale}"
    }

    private fun fileIdentity(source: ImageSource): String? {
        (source.metadata as? ContentMetadata)?.let { return "${it.uri}|${it.assetFileDescriptor.length}" }
        val path = source.fileOrNull() ?: return null
        val metadata = source.fileSystem.metadataOrNull(path) ?: return null
        return "$path|${metadata.size}|${metadata.lastModifiedAtMillis}"
    }

    private fun String?.isVideo(): Boolean = this?.startsWith("video/") == true

    internal companion object {
        /** Covers a grid tile on a phone or tablet, including Large size; anything larger is shown from the original file. */
        const val MAX_THUMBNAIL_PX = 1024
        private const val STORED_MIME_TYPE = "image/webp"
        private const val STORED_QUALITY = 85
    }
}
