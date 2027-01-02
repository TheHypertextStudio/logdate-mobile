package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.download.checkedModelPackageReady
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class TarModelArchiveTest {
    @Test
    fun extractsDotSlashPrefixedArchiveIntoStagingRoot() {
        val root = Files.createTempDirectory("tar-model-archive").toFile()
        try {
            val archive = File(root, "model.tar.bz2")
            val staging = File(root, "staging")
            val required = listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")
            val folder = "./sherpa-onnx-nemo-parakeet_tdt_transducer_110m-en-36000-int8"
            TarArchiveOutputStream(BZip2CompressorOutputStream(archive.outputStream())).use { tar ->
                tar.putArchiveEntry(TarArchiveEntry("./"))
                tar.closeArchiveEntry()
                tar.putArchiveEntry(TarArchiveEntry("$folder/"))
                tar.closeArchiveEntry()
                for (name in required) {
                    val bytes = "fixture-$name".toByteArray()
                    tar.putArchiveEntry(TarArchiveEntry("$folder/$name").apply { size = bytes.size.toLong() })
                    tar.write(bytes)
                    tar.closeArchiveEntry()
                }
            }

            extractModelArchive(archive, staging)

            assertTrue(checkedModelPackageReady(staging.path, required))
        } finally {
            root.deleteRecursively()
        }
    }
}
