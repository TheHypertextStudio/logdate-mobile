package app.logdate.client.stickerkit

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File

/** Writes test artwork to disk as PNG or WebP, the two formats sticker artwork is stored in. */
internal object TestArtworkFiles {
    fun write(
        image: ImageBitmap,
        format: EncodedImageFormat,
        target: File? = null,
    ): File {
        val suffix = if (format == EncodedImageFormat.PNG) ".png" else ".webp"
        val file = target ?: File.createTempFile("sticker-artwork", suffix).apply { deleteOnExit() }
        file.parentFile?.mkdirs()
        val encoded = requireNotNull(Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(format, 100))
        file.writeBytes(encoded.bytes)
        return file
    }
}
