package app.logdate.feature.print.card

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal actual suspend fun ImageBitmap.toJpeg(): ByteArray =
    withContext(Dispatchers.Default) {
        val output = ByteArrayOutputStream()
        check(asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) { "The page could not be encoded" }
        output.toByteArray()
    }

private const val JPEG_QUALITY = 95
