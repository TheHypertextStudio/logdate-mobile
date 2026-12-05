package app.logdate.feature.core.export

import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class WritebackFileOutputStreamTest {
    @Test
    fun `writes every byte across many flushes to storage`() {
        val file = Files.createTempFile("writeback-", ".bin").toFile()
        try {
            val bytes = Random(7).nextBytes(10_000)
            WritebackFileOutputStream(file, syncEveryBytes = 1_024).use { output ->
                output.write(bytes[0].toInt())
                output.write(bytes, 1, 4_999)
                bytes.drop(5_000).chunked(333).forEach { chunk -> output.write(chunk.toByteArray()) }
            }

            assertContentEquals(bytes, file.readBytes())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `refuses a flush interval that never flushes`() {
        val file = Files.createTempFile("writeback-", ".bin").toFile()
        try {
            assertFailsWith<IllegalArgumentException> { WritebackFileOutputStream(file, syncEveryBytes = 0) }
        } finally {
            file.delete()
        }
    }
}
