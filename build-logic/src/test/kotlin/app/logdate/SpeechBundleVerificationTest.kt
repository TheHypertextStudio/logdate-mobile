package app.logdate

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class SpeechBundleVerificationTest {
    private val root: File = createTempDirectory("speech-bundle-verify").toFile()

    @Test
    fun `accepts a bundle containing the default Kroko and VAD assets`() {
        val bundle =
            writeBundle(
                "valid.aab",
                "speechrecognition/manifest/AndroidManifest.xml" to "<dist:install-time />",
                "speechrecognition/assets/sherpa-onnx-stt-en-kroko.zip" to "kroko",
                "speechrecognition/assets/silero-vad.zip" to "vad",
                "speechrecognition/dex/classes.dex" to "SpeechRecognitionProvider",
                "speechrecognition/lib/arm64-v8a/libsherpa-onnx-jni.so" to "native",
            )

        verifySpeechRecognitionBundle(bundle)
    }

    @Test
    fun `rejects a bundle containing only the retired speech assets`() {
        val bundle =
            writeBundle(
                "retired.aab",
                "speechrecognition/manifest/AndroidManifest.xml" to "<dist:install-time />",
                "speechrecognition/assets/sherpa-onnx-stt-en.zip" to "old-stt",
                "speechrecognition/assets/sherpa-onnx-punct-en.zip" to "old-punct",
                "speechrecognition/assets/silero-vad.zip" to "vad",
                "speechrecognition/dex/classes.dex" to "SpeechRecognitionProvider",
                "speechrecognition/lib/arm64-v8a/libsherpa-onnx-jni.so" to "native",
            )

        val failure = assertFailsWith<IllegalStateException> { verifySpeechRecognitionBundle(bundle) }

        assertContains(failure.message.orEmpty(), "sherpa-onnx-stt-en-kroko.zip")
    }

    private fun writeBundle(
        name: String,
        vararg entries: Pair<String, String>,
    ): File {
        val file = root.resolve(name)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((path, content) in entries) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.ISO_8859_1))
                zip.closeEntry()
            }
        }
        return file
    }
}
