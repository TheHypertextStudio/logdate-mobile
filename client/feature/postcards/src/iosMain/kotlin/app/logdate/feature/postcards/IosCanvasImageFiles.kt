package app.logdate.feature.postcards

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import app.logdate.feature.postcards.ui.CanvasImageFiles
import io.github.aakira.napier.Napier
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile

/** Keeps finished images in a temporary folder, which the system empties. */
class IosCanvasImageFiles : CanvasImageFiles {
    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    override suspend fun write(
        name: String,
        image: ImageBitmap,
        isPhotographic: Boolean,
    ): String? =
        withContext(Dispatchers.IO) {
            val format = if (isPhotographic) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
            val bytes = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(format, JPEG_QUALITY)?.bytes ?: return@withContext null
            val path = NSTemporaryDirectory() + if (isPhotographic) "$name.jpg" else "$name.png"
            val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            if (data.writeToFile(path, atomically = true)) {
                NSURL.fileURLWithPath(path).absoluteString
            } else {
                Napier.e("Could not write a finished canvas image")
                null
            }
        }

    private companion object {
        const val JPEG_QUALITY = 92
    }
}
