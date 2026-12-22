package app.logdate.feature.stickers.vision

import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.posix.memcpy

/** Decodes photos once for segmentation. */
object VisionImageLoader {
    const val MAX_LONG_EDGE_PX: Int = 1536

    /**
     * Decodes the file at the absolute [path] with its orientation applied; null when it is missing or not an
     * image. Callers resolve stored references to a path first (`MediaFileResolver.filePath`).
     */
    fun load(
        path: String,
        maxLongEdgePx: Int = MAX_LONG_EDGE_PX,
    ): VisionRaster? {
        if (!path.startsWith("/")) return null
        val cfUrl = CFBridgingRetain(NSURL.fileURLWithPath(path)) ?: return null
        val source =
            try {
                CGImageSourceCreateWithURL(cfUrl.reinterpret(), null)
            } finally {
                CFRelease(cfUrl)
            }
        return source?.let { decodeSource(it, maxLongEdgePx) }
    }

    /** Decodes encoded image [data] (JPEG, HEIC, PNG and anything else ImageIO reads) the same way as [load]. */
    fun decode(
        data: ByteArray,
        maxLongEdgePx: Int = MAX_LONG_EDGE_PX,
    ): VisionRaster? {
        if (data.isEmpty()) return null
        val cfData =
            data.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret<UByteVar>(), data.size.toLong()) }
                ?: return null
        val source =
            try {
                CGImageSourceCreateWithData(cfData, null)
            } finally {
                CFRelease(cfData)
            }
        return source?.let { decodeSource(it, maxLongEdgePx) }
    }

    /** Takes ownership of [source] and releases it. */
    private fun decodeSource(
        source: CGImageSourceRef,
        maxLongEdgePx: Int,
    ): VisionRaster? {
        try {
            val oriented = orientedImage(source, maxLongEdgePx) ?: return null
            try {
                return render(oriented)
            } finally {
                CGImageRelease(oriented)
            }
        } finally {
            CFRelease(source)
        }
    }

    /** ImageIO's thumbnailer applies the EXIF orientation and the size limit in one decode. */
    private fun orientedImage(
        source: CGImageSourceRef,
        maxLongEdgePx: Int,
    ): CGImageRef? =
        memScoped {
            val options =
                CFDictionaryCreateMutable(null, 3, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
                    ?: return null
            try {
                val size = alloc<IntVar>().apply { value = maxLongEdgePx }
                val maxSize = CFNumberCreate(null, kCFNumberIntType, size.ptr) ?: return null
                CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
                CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
                CFDictionaryAddValue(options, kCGImageSourceThumbnailMaxPixelSize, maxSize)
                CFRelease(maxSize)
                CGImageSourceCreateThumbnailAtIndex(source, 0uL, options)
            } finally {
                CFRelease(options)
            }
        }

    /** Redraws into an sRGB, premultiplied RGBA8888 bitmap and keeps both the bytes and an image of them. */
    private fun render(image: CGImageRef): VisionRaster? {
        val width = CGImageGetWidth(image).toInt()
        val height = CGImageGetHeight(image).toInt()
        if (width <= 0 || height <= 0) return null
        val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return null
        try {
            val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
            val context =
                CGBitmapContextCreate(null, width.toULong(), height.toULong(), 8uL, (width * 4).toULong(), colorSpace, bitmapInfo)
                    ?: return null
            try {
                CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
                val pixels = CGBitmapContextGetData(context) ?: return null
                val rgba = ByteArray(width * height * 4)
                rgba.usePinned { memcpy(it.addressOf(0), pixels, rgba.size.toULong()) }
                val normalized = CGBitmapContextCreateImage(context) ?: return null
                return VisionRaster(width, height, rgba, normalized)
            } finally {
                CGContextRelease(context)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }
}
