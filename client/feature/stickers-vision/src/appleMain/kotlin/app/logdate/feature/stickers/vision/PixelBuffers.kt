package app.logdate.feature.stickers.vision

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetPixelFormatType
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferLock_ReadOnly
import platform.CoreVideo.kCVPixelFormatType_OneComponent32Float
import platform.CoreVideo.kCVPixelFormatType_OneComponent8
import platform.CoreVideo.kCVReturnSuccess
import platform.posix.memcpy

/** Copies Vision's pixel buffers into Kotlin arrays without retaining or releasing them; ownership stays with the caller. */
internal object PixelBuffers {
    fun readLabels(buffer: CVPixelBufferRef): Result<LabelMap> =
        read(buffer) { rows, bytesPerRow, width, height, format ->
            if (format != kCVPixelFormatType_OneComponent8) return@read unsupported(format)
            Result.success(LabelMap(width, height, PixelRows.packBytes(rows, bytesPerRow, width, height)))
        }

    fun readAlpha(
        buffer: CVPixelBufferRef,
        expectedWidth: Int,
        expectedHeight: Int,
    ): Result<ByteArray> =
        read(buffer) { rows, bytesPerRow, width, height, format ->
            if (width != expectedWidth || height != expectedHeight) {
                return@read Result.failure(
                    VisionException(-1, "Vision returned a ${width}x$height mask for a ${expectedWidth}x$expectedHeight photo"),
                )
            }
            when (format) {
                kCVPixelFormatType_OneComponent32Float -> Result.success(PixelRows.floatsToAlpha(rows, bytesPerRow, width, height))
                kCVPixelFormatType_OneComponent8 -> Result.success(PixelRows.packBytes(rows, bytesPerRow, width, height))
                else -> unsupported(format)
            }
        }

    private inline fun <T> read(
        buffer: CVPixelBufferRef,
        block: (rows: ByteArray, bytesPerRow: Int, width: Int, height: Int, format: UInt) -> Result<T>,
    ): Result<T> {
        val locked = CVPixelBufferLockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly)
        if (locked != kCVReturnSuccess) return Result.failure(VisionException(locked.toLong(), "Locking a Vision mask failed"))
        try {
            val width = CVPixelBufferGetWidth(buffer).toInt()
            val height = CVPixelBufferGetHeight(buffer).toInt()
            val bytesPerRow = CVPixelBufferGetBytesPerRow(buffer).toInt()
            val base = CVPixelBufferGetBaseAddress(buffer) ?: return Result.failure(VisionException(-1, "A Vision mask had no pixels"))
            val rows = ByteArray(bytesPerRow * height)
            if (rows.isNotEmpty()) rows.usePinned { memcpy(it.addressOf(0), base, rows.size.toULong()) }
            return block(rows, bytesPerRow, width, height, CVPixelBufferGetPixelFormatType(buffer))
        } finally {
            CVPixelBufferUnlockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly)
        }
    }

    private fun <T> unsupported(format: UInt): Result<T> =
        Result.failure(VisionException(-1, "Unsupported Vision mask pixel format ${fourCharCode(format)}"))
}

/** A Core Video pixel format as its four-character code, for example `L00f`. */
internal fun fourCharCode(format: UInt): String =
    (0..3).map { index -> ((format shr (24 - index * 8)) and 0xFFu).toInt().toChar() }.joinToString("")
