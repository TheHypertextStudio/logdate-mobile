package app.logdate.client.media.audio

import app.logdate.client.media.audio.sherpa.DesktopWavDecoder
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopWavDecoderTest {
    private val decoder = DesktopWavDecoder()

    @Test
    fun `a recording is read about a second at a time and none of it is lost`() =
        runTest {
            val recording = recording(seconds = 5)
            try {
                val pieces = decoder.streamMono16kHz(recording.path).toList()

                assertTrue(pieces.size >= 5, "Read in ${pieces.size} pieces")
                assertTrue(pieces.all { it.size <= 16_000 })
                assertTrue(abs(pieces.sumOf { it.size } - 5 * 16_000) < 160, "Read ${pieces.sumOf { it.size }} samples")
                assertTrue(pieces.maxOf { piece -> piece.maxOf(::abs) } > 0.3f, "The sound was lost")
            } finally {
                recording.delete()
            }
        }

    @Test
    fun `a missing recording is a failure and not silence`() =
        runTest {
            assertFailsWith<FileNotFoundException> { decoder.streamMono16kHz("/no/such/recording.wav").toList() }
        }

    /** A tone in the format the desktop app records. */
    private fun recording(seconds: Int): File {
        val format = AudioFormat(44_100f, 16, 2, true, false)
        val frames = 44_100 * seconds
        val bytes = ByteArray(frames * 4)
        repeat(frames) { frame ->
            val sample = (sin(2 * PI * 440 * frame / 44_100) * 16_000).toInt()
            repeat(2) { channel ->
                bytes[frame * 4 + channel * 2] = sample.toByte()
                bytes[frame * 4 + channel * 2 + 1] = (sample shr 8).toByte()
            }
        }
        val file = File.createTempFile("recording", ".wav")
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(bytes), format, frames.toLong()), AudioFileFormat.Type.WAVE, file)
        return file
    }
}
