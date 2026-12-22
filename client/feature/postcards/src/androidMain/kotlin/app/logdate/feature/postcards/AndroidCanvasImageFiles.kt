package app.logdate.feature.postcards

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import app.logdate.feature.postcards.ui.CanvasImageFiles
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Keeps finished images in the app's cache.
 *
 * Returns the file's own address. The share sheet turns it into one other apps can open, and saving to
 * the photo library reads the picture's date from the file, which a file provider address doesn't carry.
 */
class AndroidCanvasImageFiles(
    private val context: Context,
) : CanvasImageFiles {
    override suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String? =
        withContext(Dispatchers.IO) {
            try {
                val folder = File(context.externalCacheDir ?: context.cacheDir, FOLDER).apply { mkdirs() }
                trimOldest(folder)
                val file = File(folder, if (isPhotographic) "$name.jpg" else "$name.png")
                val format = if (isPhotographic) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                val isWritten = file.outputStream().use { image.asAndroidBitmap().compress(format, JPEG_QUALITY, it) }
                if (isWritten) Uri.fromFile(file).toString() else null
            } catch (e: IOException) {
                Napier.e("Could not write a finished canvas image", e)
                null
            }
        }

    private fun trimOldest(folder: File) {
        folder
            .listFiles()
            .orEmpty()
            .sortedByDescending(File::lastModified)
            .drop(MAX_FILES)
            .forEach(File::delete)
    }

    private companion object {
        const val FOLDER = "postcards"
        const val JPEG_QUALITY = 92

        /** Two full carousels, so sharing one again soon after still works. */
        const val MAX_FILES = 40
    }
}
