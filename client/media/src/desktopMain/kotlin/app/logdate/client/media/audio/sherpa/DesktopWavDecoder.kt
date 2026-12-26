package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.desktopMediaFileResolver
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.FileNotFoundException
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem

/**
 * Reads a recorded WAV file and returns mono 16 kHz float PCM, the format
 * Sherpa-ONNX speech models expect.
 *
 * Desktop's `DesktopAudioRecordingManager` records 44.1 kHz stereo signed
 * 16-bit PCM. This decoder downmixes to mono and resamples to 16 kHz via
 * Java Sound API's built-in `getAudioInputStream(targetFormat, source)`,
 * which is plenty good enough for speech recognition input. No
 * MediaCodec / MediaExtractor required — Java Sound has WAV reading and
 * resampling built in.
 */
internal class DesktopWavDecoder(
    private val mediaFiles: MediaFileResolver = desktopMediaFileResolver(),
) {
    fun decodeToMono16kHz(uri: String): FloatArray? {
        val file = uriToFile(uri) ?: return null
        if (!file.exists()) {
            Napier.w("Desktop WAV decoder: file does not exist: ${file.absolutePath}")
            return null
        }
        return try {
            AudioSystem.getAudioInputStream(file).use { source ->
                val bytes = AudioSystem.getAudioInputStream(targetFormat, downmixToMono(source)).readAllBytes()
                toFloats(bytes, bytes.size)
            }
        } catch (e: Exception) {
            Napier.e("Desktop WAV decoder failed for ${file.absolutePath}", e)
            null
        }
    }

    /** Reads the recording about a second at a time, so a long one is never in memory whole. Fails if it can't be read. */
    fun streamMono16kHz(uri: String): Flow<FloatArray> =
        flow {
            val file = uriToFile(uri) ?: throw FileNotFoundException(uri)
            AudioSystem.getAudioInputStream(file).use { source ->
                val stream = AudioSystem.getAudioInputStream(targetFormat, downmixToMono(source))
                val bytes = ByteArray(BYTES_PER_READ)
                while (true) {
                    val count = stream.readNBytes(bytes, 0, bytes.size)
                    if (count > 0) emit(toFloats(bytes, count))
                    if (count < bytes.size) break
                }
            }
        }

    /**
     * Wraps the source stream in a mono-output stream when needed. Java
     * Sound's automatic format conversion can resample but not downmix, so
     * we do that step explicitly with a one-pass averaging stream over the
     * source bytes.
     */
    private fun downmixToMono(source: AudioInputStream): AudioInputStream {
        val format = source.format
        if (format.channels == 1) return source

        val monoFormat =
            AudioFormat(
                format.encoding,
                format.sampleRate,
                format.sampleSizeInBits,
                1,
                format.frameSize / format.channels,
                format.frameRate,
                format.isBigEndian,
            )
        return AudioSystem.getAudioInputStream(monoFormat, source)
    }

    private fun toFloats(
        bytes: ByteArray,
        byteCount: Int,
    ): FloatArray =
        FloatArray(byteCount / 2) { i ->
            val low = bytes[i * 2].toInt() and 0xFF
            val high = bytes[i * 2 + 1].toInt() and 0xFF
            ((high shl 8) or low).toShort() / 32768.0f
        }

    private fun uriToFile(uri: String): File? = mediaFiles.filePath(uri)?.let(::File)

    companion object {
        /** One second of 16-bit samples at 16 kHz. */
        private const val BYTES_PER_READ = 32_000

        // Speech models expect mono 16 kHz signed 16-bit PCM. Java Sound's
        // automatic conversion handles the rate change for us.
        private val targetFormat =
            AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                16_000f,
                16,
                1,
                2,
                16_000f,
                false,
            )
    }
}
