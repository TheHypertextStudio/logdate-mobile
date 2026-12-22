package app.logdate.feature.print.card

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

internal actual suspend fun ImageBitmap.toJpeg(): ByteArray =
    withContext(Dispatchers.Default) {
        val encoded = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.JPEG, JPEG_QUALITY)
        checkNotNull(encoded) { "The page could not be encoded" }.bytes
    }

private const val JPEG_QUALITY = 95
