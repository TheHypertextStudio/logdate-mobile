package app.logdate.ui.audio.waveform

import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.asSound
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SoundWaveformLevelsTest {
    @Test
    fun `a wider space holds more beads and always at least one`() {
        assertTrue(beadCount(400f, 5f) > beadCount(200f, 5f))
        assertEquals(1, beadCount(1f, 5f))
        assertEquals(1, beadCount(200f, 0f))
    }

    @Test
    fun `louder speech makes taller beads without leaving the space`() {
        val levels = listOf(0f, .1f, .3f, .6f, 1f).map(::beadLevel)

        assertEquals(levels.sorted(), levels)
        assertEquals(0f, levels.first())
        assertEquals(1f, levels.last(), .001f)
    }

    @Test
    fun `broken samples rest instead of drawing off the edge`() {
        assertEquals(0f, beadLevel(Float.NaN))
        assertEquals(0f, beadLevel(Float.POSITIVE_INFINITY))
        assertEquals(1f, beadLevel(-4f), .001f)
    }

    @Test
    fun `a pause between phrases stays visible in a long recording`() {
        val phrase = List(100) { .8f }
        val levels = beadLevels((phrase + List(100) { 0f } + phrase).asSound(), 9)

        assertTrue(levels[4] < .05f)
        assertTrue(levels[0] > .8f && levels[8] > .8f)
    }

    @Test
    fun `a short recording slopes between its few samples`() {
        val levels = beadLevels(listOf(0f, 1f).asSound(), 5)

        assertEquals(levels.sorted(), levels.toList())
        assertEquals(0f, levels.first())
        assertEquals(1f, levels.last(), .001f)
    }

    @Test
    fun `no samples is a row of resting beads`() {
        assertEquals(List(6) { 0f }, beadLevels(emptyList(), 6).toList())
    }

    @Test
    fun `a waveform that arrives late grows from rest`() {
        val loaded = listOf(SoundSample(.4f, lift = -.6f), SoundSample(.8f, lift = 1f))

        assertTrue(blendAmplitudes(emptyList(), loaded, 0f).all { it.level == 0f })
        assertEquals(listOf(SoundSample(.2f, lift = -.3f), SoundSample(.4f, lift = .5f)), blendAmplitudes(emptyList(), loaded, .5f))
        assertEquals(loaded, blendAmplitudes(emptyList(), loaded, 1f))
    }

    @Test
    fun `a bead sits where its loudest moments were spoken`() {
        val word = SoundSample(.8f, lift = .9f)
        val breath = SoundSample(.02f, lift = -1f)

        val lifts = beadLifts(listOf(word, breath, breath, word, breath, breath), 2)

        assertTrue(lifts.all { it > .8f })
    }

    @Test
    fun `silence stays in the middle`() {
        assertEquals(List(4) { 0f }, beadLifts(emptyList(), 4).toList())
        assertEquals(List(4) { 0f }, beadLifts(List(20) { SoundSample(0f, lift = 1f) }, 4).toList())
    }

    @Test
    fun `fewer samples than beads still place every bead`() {
        assertEquals(listOf(-1f, -1f, 1f, 1f), beadLifts(listOf(SoundSample(.5f, -1f), SoundSample(.5f, 1f)), 4).toList())
    }
}
