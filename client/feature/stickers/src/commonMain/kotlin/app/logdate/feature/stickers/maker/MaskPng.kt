package app.logdate.feature.stickers.maker

import app.logdate.client.stickerkit.AlphaMask

/**
 * Encodes an [AlphaMask] as an 8-bit grayscale PNG, the file a cut-out sticker stores its mask in.
 *
 * Android's media store accepts image, video and audio types only, so a mask is stored as a real
 * image that any PNG decoder reads back. Each row uses PNG's "Up" filter, which turns a row that
 * repeats the one above into zeros, and the deflate stream encodes runs of equal bytes as
 * distance-one matches with deflate's fixed Huffman table. Selection masks are long runs of 0 and
 * 255, so the files stay small without a general-purpose compressor, and the bytes are identical
 * on every platform.
 */
internal object MaskPng {
    const val MIME_TYPE: String = "image/png"

    fun encode(mask: AlphaMask): ByteArray {
        val out = ByteBuilder(mask.width * mask.height / 16 + 128)
        out.add(SIGNATURE)
        out.chunk(IHDR, header(mask))
        out.chunk(IDAT, zlib(upFilteredRows(mask)))
        out.chunk(IEND, ByteArray(0))
        return out.toByteArray()
    }

    internal fun crc32(vararg parts: ByteArray): Int {
        var crc = -1
        for (part in parts) {
            for (byte in part) {
                crc = CRC_TABLE[(crc xor byte.toInt()) and 0xFF] xor (crc ushr 8)
            }
        }
        return crc.inv()
    }

    internal fun adler32(bytes: ByteArray): Int {
        var a = 1
        var b = 0
        for (byte in bytes) {
            a = (a + (byte.toInt() and 0xFF)) % ADLER_MODULUS
            b = (b + a) % ADLER_MODULUS
        }
        return (b shl 16) or a
    }

    private fun header(mask: AlphaMask): ByteArray =
        ByteBuilder(13)
            .apply {
                addInt(mask.width)
                addInt(mask.height)
                add(BIT_DEPTH)
                add(COLOR_TYPE_GRAYSCALE)
                add(0)
                add(0)
                add(0)
            }.toByteArray()

    private fun upFilteredRows(mask: AlphaMask): ByteArray {
        val width = mask.width
        val rows = ByteArray(mask.height * (width + 1))
        for (y in 0 until mask.height) {
            val rowStart = y * (width + 1)
            rows[rowStart] = FILTER_UP
            for (x in 0 until width) {
                val current = mask.alpha[y * width + x].toInt() and 0xFF
                val above = if (y == 0) 0 else mask.alpha[(y - 1) * width + x].toInt() and 0xFF
                rows[rowStart + 1 + x] = (current - above).toByte()
            }
        }
        return rows
    }

    private fun zlib(data: ByteArray): ByteArray {
        val out = ByteBuilder(data.size / 32 + 64)
        out.add(ZLIB_CMF)
        out.add(ZLIB_FLG)
        deflateFixed(data, BitWriter(out))
        out.addInt(adler32(data))
        return out.toByteArray()
    }

    private fun deflateFixed(
        data: ByteArray,
        writer: BitWriter,
    ) {
        writer.bits(1, 1)
        writer.bits(1, 2)
        var index = 0
        while (index < data.size) {
            writer.literal(data[index].toInt() and 0xFF)
            index += 1
            var run = 0
            while (index + run < data.size && data[index + run] == data[index - 1]) run += 1
            while (run >= MIN_MATCH) {
                val length = minOf(run, MAX_MATCH)
                writer.match(length)
                index += length
                run -= length
            }
        }
        writer.symbol(END_OF_BLOCK)
        writer.flush()
    }

    private fun ByteBuilder.chunk(
        type: ByteArray,
        data: ByteArray,
    ) {
        addInt(data.size)
        add(type)
        add(data)
        addInt(crc32(type, data))
    }

    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val IHDR = "IHDR".encodeToByteArray()
    private val IDAT = "IDAT".encodeToByteArray()
    private val IEND = "IEND".encodeToByteArray()
    private const val BIT_DEPTH = 8
    private const val COLOR_TYPE_GRAYSCALE = 0
    private const val FILTER_UP: Byte = 2
    private const val ZLIB_CMF = 0x78
    private const val ZLIB_FLG = 0x01
    private const val ADLER_MODULUS = 65521
    private const val MIN_MATCH = 3
    private const val MAX_MATCH = 258
    private const val END_OF_BLOCK = 256
    private val CRC_TABLE =
        IntArray(256) { n ->
            var c = n
            repeat(8) { c = if (c and 1 != 0) CRC_POLYNOMIAL xor (c ushr 1) else c ushr 1 }
            c
        }
    private const val CRC_POLYNOMIAL = 0xEDB88320.toInt()
}

/** Writes deflate's least-significant-bit-first stream; Huffman codes go in most significant bit first. */
private class BitWriter(
    private val out: ByteBuilder,
) {
    private var buffer = 0
    private var count = 0

    fun bits(
        value: Int,
        length: Int,
    ) {
        buffer = buffer or (value shl count)
        count += length
        while (count >= 8) {
            out.add(buffer and 0xFF)
            buffer = buffer ushr 8
            count -= 8
        }
    }

    fun literal(value: Int) {
        if (value < 144) huffman(0x30 + value, 8) else huffman(0x190 + value - 144, 9)
    }

    fun symbol(value: Int) {
        if (value < 280) huffman(value - 256, 7) else huffman(0xC0 + value - 280, 8)
    }

    fun match(length: Int) {
        val index = LENGTH_BASE.indexOfLast { it <= length }
        symbol(257 + index)
        val extra = LENGTH_EXTRA[index]
        if (extra > 0) bits(length - LENGTH_BASE[index], extra)
        huffman(0, 5)
    }

    fun flush() {
        if (count == 0) return
        out.add(buffer and 0xFF)
        buffer = 0
        count = 0
    }

    private fun huffman(
        code: Int,
        length: Int,
    ) {
        var reversed = 0
        var remaining = code
        repeat(length) {
            reversed = (reversed shl 1) or (remaining and 1)
            remaining = remaining ushr 1
        }
        bits(reversed, length)
    }

    private companion object {
        val LENGTH_BASE =
            intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val LENGTH_EXTRA = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    }
}

private class ByteBuilder(
    initialCapacity: Int,
) {
    private var bytes = ByteArray(initialCapacity.coerceAtLeast(16))
    private var size = 0

    fun add(value: Int) {
        ensureCapacity(size + 1)
        bytes[size] = value.toByte()
        size += 1
    }

    fun add(values: ByteArray) {
        ensureCapacity(size + values.size)
        values.copyInto(bytes, size)
        size += values.size
    }

    fun addInt(value: Int) {
        add(value ushr 24)
        add(value ushr 16)
        add(value ushr 8)
        add(value)
    }

    fun toByteArray(): ByteArray = bytes.copyOf(size)

    private fun ensureCapacity(required: Int) {
        if (required > bytes.size) bytes = bytes.copyOf(maxOf(required, bytes.size * 2))
    }
}
