package app.logdate.feature.onboarding.ui.opening

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WavTest {
    @Test
    fun `finds the samples and rate of a PCM clip`() {
        val samples = ByteArray(10) { it.toByte() }
        val clip = Wav.parse(wav(sampleRate = 16_000, samples = samples))!!
        assertEquals(16_000, clip.sampleRate)
        assertEquals(44, clip.offset)
        assertEquals(10, clip.length)
    }

    @Test
    fun `refuses bytes that are not a WAV clip`() {
        assertNull(Wav.parse(ByteArray(64)))
    }

    private fun wav(
        sampleRate: Int,
        samples: ByteArray,
    ): ByteArray {
        fun int(value: Int) = ByteArray(4) { (value shr (8 * it)).toByte() }

        fun short(value: Int) = ByteArray(2) { (value shr (8 * it)).toByte() }
        val fmt = short(1) + short(1) + int(sampleRate) + int(sampleRate * 2) + short(2) + short(16)
        val body =
            "WAVE".encodeToByteArray() + "fmt ".encodeToByteArray() + int(16) + fmt + "data".encodeToByteArray() +
                int(samples.size) +
                samples
        return "RIFF".encodeToByteArray() + int(body.size) + body
    }
}
