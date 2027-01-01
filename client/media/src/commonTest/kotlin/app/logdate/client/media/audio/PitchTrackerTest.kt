package app.logdate.client.media.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PitchTrackerTest {
    @Test
    fun `low and high voices are heard at their own pitch at every recording rate`() {
        for (rate in listOf(8_000, 16_000, 44_100, 48_000)) {
            for (hertz in listOf(85f, 120f, 210f, 330f)) {
                val heard = pitches(rate) { voice(hertz, it) }.filterNotNull()

                assertTrue(heard.size > 5, "$hertz Hz at $rate was heard ${heard.size} times")
                assertTrue(heard.all { it.isVoice })
                heard.forEach { assertEquals(PitchTracker.semitones(hertz), it.semitones, .5f, "$hertz Hz at $rate") }
            }
        }
    }

    @Test
    fun `silence has no pitch and rain is not a voice`() {
        assertTrue(pitches(16_000) { 0f }.all { it == null })
        assertTrue(rain().filterNotNull().count { it.isVoice } <= 1)
    }

    @Test
    fun `birds sound higher than traffic`() {
        val birds = pitches(44_100) { (.2 * sin(2 * PI * 4_000 * it)).toFloat() }.filterNotNull()
        val traffic = pitches(44_100) { (.2 * sin(2 * PI * 40 * it)).toFloat() }.filterNotNull()

        assertTrue(birds.isNotEmpty() && traffic.isNotEmpty())
        assertTrue(birds.none { it.isVoice })
        assertTrue(birds.minOf { it.semitones } > traffic.maxOf { it.semitones } + 24f)
    }

    @Test
    fun `a long recording is looked at less often`() {
        val often = pitches(16_000) { voice(120f, it) }.size
        val rarely = pitches(16_000, everyMs = 200) { voice(120f, it) }.size

        assertEquals(5, rarely)
        assertTrue(often > rarely * 3)
    }

    @Test
    fun `a finished recording rises and falls around the usual pitch`() {
        val lifts = soundLifts(listOf(20f, 20f, 22f, 24f, 24f, 22f, 20f, 18f, 16f, 16f, 18f, 20f, 20f).map(::voice))

        assertEquals(0f, lifts.first(), .01f)
        assertTrue(lifts[3] > .5f)
        assertTrue(lifts[8] < -.5f)
        assertTrue(lifts.all { it in -1f..1f })
    }

    @Test
    fun `a moment with no pitch follows the moments around it`() {
        val lifts = soundLifts(listOf(null, 10f, null, 20f, null, 30f, null).map { it?.let(::voice) })

        assertEquals(lifts.sorted(), lifts)
    }

    @Test
    fun `too little voice stays level`() {
        assertEquals(List(4) { 0f }, soundLifts(listOf(null, voice(12f), voice(30f), null)))
        assertEquals(emptyList(), soundLifts(emptyList()))
    }

    @Test
    fun `a live voice lifts when it rises and eases back in a pause`() {
        val live = LiveSoundLift()
        repeat(20) { live.next(voice(20f)) }
        assertEquals(0f, live.next(voice(20f)), .01f)

        val raised = List(4) { live.next(voice(25f)) }.last()
        assertTrue(raised > .5f)

        val paused = List(10) { live.next(null) }
        assertTrue(paused.zipWithNext().all { (before, after) -> abs(after) < abs(before) })
        assertTrue(assertNotNull(paused.lastOrNull()) < .1f)
    }

    @Test
    fun `other sounds do not move someone who is speaking`() {
        val spoken = List(12) { if (it % 2 == 0) voice(20f) else sound(70f) }

        assertTrue(soundLifts(spoken).all { it == 0f })
        val live = LiveSoundLift()
        assertTrue(spoken.map { live.next(it) }.all { it == 0f })
    }

    @Test
    fun `without a voice birds sit high and steady rain stays level`() {
        val steady = List(20) { sound(75f) }
        val birds = steady.take(8) + List(3) { sound(95f) } + steady.take(8)

        assertTrue(soundLifts(steady).all { it == 0f })
        assertTrue(soundLifts(birds)[9] > .8f)
        assertTrue(soundLifts(rain()).all { abs(it) < .3f })
        val live = LiveSoundLift()
        assertTrue(birds.map { live.next(it) }[10] > .5f)
    }

    private fun voice(semitones: Float) = HeardPitch(semitones, isVoice = true)

    private fun sound(semitones: Float) = HeardPitch(semitones, isVoice = false)

    private fun rain(): List<HeardPitch?> {
        val random = Random(4)
        return pitches(16_000) { random.nextFloat() - .5f }
    }

    private fun pitches(
        rate: Int,
        everyMs: Int = PitchTracker.SHORTEST_STEP_MS,
        sampleAt: (Float) -> Float,
    ): List<HeardPitch?> =
        buildList {
            val tracker = PitchTracker(rate, everyMs) { add(it) }
            repeat(rate) { tracker.add(sampleAt(it.toFloat() / rate)) }
        }

    /** A voice is a note with overtones, and the second is often the loudest. */
    private fun voice(
        hertz: Float,
        seconds: Float,
    ): Float {
        val turn = 2.0 * PI * hertz * seconds
        return (.2 * sin(turn) + .25 * sin(2 * turn) + .1 * sin(3 * turn)).toFloat()
    }
}
