package app.logdate.client.media

import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.media.MediaPixelSize
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.makeFromFileName
import java.io.File

/**
 * Reads photo sizes with the decoder that also draws them, so both agree on rotation and formats.
 *
 * Desktop has no video decoder, so a video's size stays unknown.
 */
internal class DesktopMediaSizeReader(
    private val mediaFiles: MediaFileResolver,
) : MediaSizeReader {
    override suspend fun readSize(
        reference: String,
        isVideo: Boolean,
    ): MediaPixelSize? {
        val path = mediaFiles.filePath(reference)?.takeUnless { isVideo } ?: return null
        return withContext(Dispatchers.IO) {
            if (!File(path).isFile) return@withContext null
            try {
                Data.makeFromFileName(path).use { data ->
                    Codec.makeFromData(data).use { codec ->
                        shownSize(codec.width, codec.height, isTurnedSideways = codec.encodedOrigin.swapsWidthHeight())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.w("Couldn't read how large a photo is", e)
                null
            }
        }
    }
}
