package app.logdate.ui.audio.extraction

import app.logdate.client.media.audio.HeardPitch
import app.logdate.client.media.audio.asSound
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WaveformAmplitudeBucketsTest {
    @Test
    fun `later loud audio never rescales a published quiet bucket`() {
        val buckets = WaveformAmplitudeBuckets(3)
        buckets.add(0, 8192.0 * 8192, 1)
        buckets.add(1, 16384.0 * 16384, 1)
        val early = buckets.snapshot()[0]
        buckets.add(2, 32767.0 * 32767, 1)
        assertEquals(early, buckets.snapshot()[0])
        assertEquals(early, buckets.snapshot(final = true)[0])
        assertTrue(early.level > 0f)
    }

    @Test
    fun `unfinished bucket appears only after its PCM samples are complete`() {
        val buckets = WaveformAmplitudeBuckets(3)
        buckets.add(0, 100.0 * 100, 1)
        assertEquals(listOf(0f, 0f, 0f).asSound(), buckets.snapshot())
        buckets.add(0, 1000.0 * 1000, 1)
        buckets.add(1, 100.0 * 100, 1)
        val completeFirst = buckets.snapshot()[0]
        buckets.add(1, 32767.0 * 32767, 1)
        assertEquals(completeFirst, buckets.snapshot()[0])
        assertEquals(0f, buckets.snapshot()[1].level)
        assertTrue(buckets.snapshot(final = true)[1].level > 0f)
    }

    @Test
    fun `silence and full scale stay finite and bounded`() {
        val buckets = WaveformAmplitudeBuckets(2)
        buckets.add(0, 0.0, 10)
        buckets.add(1, 32768.0 * 32768 * 10, 10)
        assertEquals(listOf(0f, 1f).asSound(), buckets.snapshot(final = true))
    }

    @Test
    fun `a recording rises and falls only once all of it has been heard`() {
        val buckets = WaveformAmplitudeBuckets(5)
        listOf(20f, 24f, 28f, 24f, 20f).forEachIndexed { index, pitch ->
            buckets.add(index, 8192.0 * 8192, 1)
            buckets.addPitch(index, HeardPitch(pitch - 1f, isVoice = true))
            buckets.addPitch(index, HeardPitch(pitch + 1f, isVoice = true))
        }

        assertTrue(buckets.snapshot().all { it.lift == 0f })
        val lifts = buckets.snapshot(final = true).map { it.lift }
        assertTrue(lifts[2] > lifts[1] && lifts[1] > lifts[0])
        assertEquals(lifts[0], lifts[4])
    }
}
