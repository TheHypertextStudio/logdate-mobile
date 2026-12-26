package app.logdate.client.media.audio.transcription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpokenSegmentTest {
    @Test
    fun `words are placed where they were spoken in the recording`() {
        val utterance = SpokenSegment(startSample = 32_000, samples = FloatArray(24_000)).timed("Hello there")

        assertEquals("Hello there", utterance?.text)
        assertEquals(2_000, utterance?.startMs)
        assertEquals(3_500, utterance?.endMs)
    }

    @Test
    fun `sound without words is left out`() {
        assertNull(SpokenSegment(startSample = 0, samples = FloatArray(16_000)).timed(" "))
    }
}
