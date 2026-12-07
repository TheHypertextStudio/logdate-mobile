package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.SpeechModelLoadDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BundledModelInstallerTest {
    private val root = Files.createTempDirectory("bundled-model").toFile()
    private val target = File(root, "sherpa-onnx-vad")
    private val model = Random(7).nextBytes(256 * 1024)
    private val zip = zipOf("silero-vad/silero_vad.onnx" to model)

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun `an install unpacks the model under its directory and marks it complete`() =
        runBlocking {
            BundledModelInstaller.ensureInstalled(target) { ByteArrayInputStream(zip) }

            assertTrue(BundledModelInstaller.isInstalled(target))
            assertContentEquals(model, target.resolve("silero_vad.onnx").readBytes())
            assertEquals(listOf("sherpa-onnx-vad"), root.list()!!.toList(), "No staging directory is left behind")
        }

    @Test
    fun `a model left half written by an earlier version is unpacked again`() =
        runBlocking {
            target.mkdirs()
            target.resolve("silero_vad.onnx").writeBytes(model.copyOf(1024))
            assertFalse(BundledModelInstaller.isInstalled(target))

            BundledModelInstaller.ensureInstalled(target) { ByteArrayInputStream(zip) }

            assertContentEquals(model, target.resolve("silero_vad.onnx").readBytes())
        }

    @Test
    fun `a failed install never exposes a partial model`() =
        runBlocking {
            assertFailsWith<IOException> {
                BundledModelInstaller.ensureInstalled(target) { FailingAfter(zip, zip.size / 2) }
            }

            assertFalse(target.exists())
            assertEquals(emptyList(), root.list()!!.toList())
        }

    @Test
    fun `concurrent callers wait for one complete install`() =
        runBlocking {
            val opens = AtomicInteger()
            val seen =
                (1..16)
                    .map {
                        async(Dispatchers.Default) {
                            BundledModelInstaller.ensureInstalled(target) {
                                opens.incrementAndGet()
                                ByteArrayInputStream(zip)
                            }
                            target.resolve("silero_vad.onnx").readBytes()
                        }
                    }.awaitAll()

            assertEquals(1, opens.get())
            seen.forEach { assertContentEquals(model, it) }
        }

    @Test
    fun `an entry that escapes the model directory is refused`() =
        runBlocking {
            val hostile = zipOf("model/../../escaped.onnx" to byteArrayOf(1))

            assertFailsWith<SecurityException> {
                BundledModelInstaller.ensureInstalled(target) { ByteArrayInputStream(hostile) }
            }

            assertFalse(File(root.parentFile, "escaped.onnx").exists())
            assertFalse(target.exists())
        }

    @Test
    fun `extraction runs on the injected dispatcher`() =
        runBlocking {
            val dispatcher = SpeechModelLoadDispatcher.background().dispatcher
            var extractionThreadName = ""

            BundledModelInstaller.ensureInstalled(target, dispatcher) {
                extractionThreadName = Thread.currentThread().name
                ByteArrayInputStream(zip)
            }

            assertTrue(
                extractionThreadName.startsWith("logdate-speech-model-loader"),
                "Expected extraction on speech model loader thread, got $extractionThreadName",
            )
        }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            for ((name, data) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(data)
                out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private class FailingAfter(
        bytes: ByteArray,
        private val limit: Int,
    ) : InputStream() {
        private val source = ByteArrayInputStream(bytes)
        private var read = 0

        override fun read(): Int {
            if (read >= limit) throw IOException("Asset read interrupted")
            read++
            return source.read()
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (read >= limit) throw IOException("Asset read interrupted")
            val count = source.read(b, off, minOf(len, limit - read))
            if (count > 0) read += count
            return count
        }
    }
}
