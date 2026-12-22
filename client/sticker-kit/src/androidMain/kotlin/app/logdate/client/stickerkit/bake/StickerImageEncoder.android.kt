package app.logdate.client.stickerkit.bake

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import app.logdate.client.stickerkit.BakeFormat
import java.io.ByteArrayOutputStream

private const val LOSSLESS_QUALITY = 100

internal actual fun platformStickerImageEncoder(): StickerImageEncoder =
    StickerImageEncoder { image, format ->
        val compressFormat =
            when (format) {
                BakeFormat.PNG -> Bitmap.CompressFormat.PNG
                BakeFormat.WEBP -> Bitmap.CompressFormat.WEBP_LOSSLESS
            }
        val stream = ByteArrayOutputStream()
        if (image.asAndroidBitmap().compress(compressFormat, LOSSLESS_QUALITY, stream)) stream.toByteArray() else null
    }
