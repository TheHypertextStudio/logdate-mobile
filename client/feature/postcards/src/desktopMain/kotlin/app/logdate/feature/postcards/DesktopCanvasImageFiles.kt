package app.logdate.feature.postcards

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import app.logdate.feature.postcards.ui.CanvasImageFiles
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException

/** Keeps finished images in a temporary folder, which the system empties. */
class DesktopCanvasImageFiles(
    private val folder: File = File(System.getProperty("java.io.tmpdir"), "logdate-postcards"),
) : CanvasImageFiles {
    override suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                val format = if (isPhotographic) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
                val bytes = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(format, JPEG_QUALITY)?.bytes ?: return@withContext null
                folder.mkdirs()
                val file = File(folder, if (isPhotographic) "$name.jpg" else "$name.png")
                file.writeBytes(bytes)
                file.toURI().toString()
            } catch (e: IOException) {
                Napier.e("Could not write a finished canvas image", e)
                null
            }
        }

    private companion object {
        const val JPEG_QUALITY = 92
    }
}
