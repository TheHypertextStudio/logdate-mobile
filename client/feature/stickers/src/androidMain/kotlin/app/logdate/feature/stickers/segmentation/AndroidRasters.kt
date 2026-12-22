package app.logdate.feature.stickers.segmentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/** Android image decoding and encoding for segmentation sessions. */
internal object AndroidRasters {
    const val MAX_DECODE_LONG_EDGE_PX: Int = 1536

    /** Decodes once: EXIF orientation applied, sRGB, software ARGB_8888, long edge at most 1536 px. */
    fun decode(
        context: Context,
        location: ImageLocation,
    ): Bitmap? {
        val source = source(context, location) ?: return null
        return try {
            val decoded =
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                    val size = fitLongEdge(info.size.width, info.size.height, MAX_DECODE_LONG_EDGE_PX)
                    decoder.setTargetSize(size.width, size.height)
                }
            decoded.asArgb8888()
        } catch (error: Exception) {
            Napier.e("Decoding a photo for segmentation failed", error)
            null
        }
    }

    /** Premultiplied RGBA bytes with row padding removed. */
    fun toRaster(bitmap: Bitmap): RgbaRaster {
        val rowBytes = bitmap.rowBytes
        val packedRow = bitmap.width * 4
        val buffer = ByteBuffer.allocate(rowBytes * bitmap.height)
        bitmap.copyPixelsToBuffer(buffer)
        val copied = buffer.array()
        if (rowBytes == packedRow) return RgbaRaster(bitmap.width, bitmap.height, copied)
        val packed = ByteArray(packedRow * bitmap.height)
        for (y in 0 until bitmap.height) System.arraycopy(copied, y * rowBytes, packed, y * packedRow, packedRow)
        return RgbaRaster(bitmap.width, bitmap.height, packed)
    }

    /** Lossless WebP (API 30+), or null when the bitmap cannot be created or the encoder fails. */
    fun encodeLosslessWebp(raster: RgbaRaster): ByteArray? {
        var bitmap: Bitmap? = null
        try {
            bitmap = Bitmap.createBitmap(raster.width, raster.height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(raster.pixels))
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, output)) return null
            return output.toByteArray()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Napier.e("Encoding the sticker artwork as lossless WebP failed", error)
            return null
        } finally {
            bitmap?.recycle()
        }
    }

    private fun source(
        context: Context,
        location: ImageLocation,
    ): ImageDecoder.Source? =
        when (location) {
            is ImageLocation.LocalFile -> {
                ImageDecoder.createSource(File(location.path))
            }

            is ImageLocation.External -> {
                ImageDecoder.createSource(context.contentResolver, Uri.parse(location.uri))
            }

            is ImageLocation.Unresolvable -> {
                Napier.e("The stored photo reference ${location.reference} cannot be resolved to a file")
                null
            }
        }

    private fun Bitmap.asArgb8888(): Bitmap? {
        if (config == Bitmap.Config.ARGB_8888) return this
        val converted = copy(Bitmap.Config.ARGB_8888, false)
        recycle()
        return converted
    }
}
