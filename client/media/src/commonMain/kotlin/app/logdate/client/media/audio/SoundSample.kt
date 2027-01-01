package app.logdate.client.media.audio

import kotlin.math.abs

/**
 * One moment of a recording, as a waveform draws it.
 *
 * @property level how loud it is, from 0 for silence to 1.
 * @property lift how high it sounds, from -1 for low to 1 for high. 0 is the usual pitch of the
 * recording, and also stands for a moment whose pitch is unknown.
 */
data class SoundSample(
    val level: Float,
    val lift: Float = 0f,
)

/** Loudness on its own, at the usual pitch throughout. */
fun List<Float>.asSound(): List<SoundSample> = map { SoundSample(it) }

/**
 * Follows a recording while it is being made, and says how far each moment is from its usual pitch.
 *
 * The usual pitch settles in over the first second or two and then moves slowly, so a deep voice and a
 * high one both rise and fall around the middle. When hardly anyone speaks, it follows how high the
 * other sounds are instead.
 */
class LiveSoundLift {
    private val voice = UsualPitch(range = 5f)
    private val sound = UsualPitch(range = SOUND_RANGE)
    private var heard = 0
    private var voiceShare = 0f
    private var lift = 0f

    /** The lift for the next moment. A [pitch] of null, such as in a pause, eases back to the middle. */
    fun next(pitch: HeardPitch?): Float {
        val target = pitch?.let(::target)
        lift += ((target ?: 0f) - lift) * if (target == null) EASE_BACK else FOLLOW
        return lift
    }

    private fun target(pitch: HeardPitch): Float? {
        heard++
        voiceShare += ((if (pitch.isVoice) 1f else 0f) - voiceShare) * maxOf(1f / heard, SLOWEST_SETTLING)
        val ownLift = (if (pitch.isVoice) voice else sound).lift(pitch.semitones)
        return ownLift.takeIf { pitch.isVoice || voiceShare < SPOKEN_SHARE }
    }

    private class UsualPitch(
        private val range: Float,
    ) {
        private var usual = 0f
        private var heard = 0

        fun lift(semitones: Float): Float {
            heard++
            usual += (semitones - usual) * maxOf(1f / heard, SLOWEST_SETTLING)
            return ((semitones - usual) / range).coerceIn(-1f, 1f)
        }
    }

    private companion object {
        const val SLOWEST_SETTLING = .03f
        const val FOLLOW = .6f
        const val EASE_BACK = .2f
    }
}

/**
 * The lift of each moment of a finished recording, from the [pitches] heard in it.
 *
 * Someone speaking is followed by the pitch of their voice, and an "s" or a pause takes the pitch of the
 * moments around it. In a recording with hardly any voice, every sound counts, so birds sit high and
 * waves sit low. The middle is the median pitch, and the range fits how much it moves, so a calm voice
 * still shows its rise and fall and steady rain stays level.
 */
fun soundLifts(pitches: List<HeardPitch?>): List<Float> {
    val known = pitches.filterNotNull()
    val isSpoken = known.count { it.isVoice } >= known.size * SPOKEN_SHARE
    val followed = pitches.map { pitch -> pitch?.takeIf { it.isVoice || !isSpoken }?.semitones }
    val heard = followed.filterNotNull().sorted()
    if (heard.size < FEWEST_PITCHES) return pitches.map { 0f }
    val usual = heard[heard.size / 2]
    val distances = heard.map { abs(it - usual) }.sorted()
    val range = maxOf(distances[distances.lastIndex * 4 / 5], if (isSpoken) SMALLEST_VOICE_RANGE else SOUND_RANGE)
    val lifts = filledIn(followed).map { ((it - usual) / range).coerceIn(-1f, 1f) }
    return lifts.indices.map { index ->
        val before = lifts[(index - 1).coerceAtLeast(0)]
        val after = lifts[(index + 1).coerceAtMost(lifts.lastIndex)]
        (before + lifts[index] * 2f + after) / 4f
    }
}

/** Slopes between the known pitches, and holds the first and last ones to the ends. */
private fun filledIn(pitches: List<Float?>): List<Float> {
    val filled = FloatArray(pitches.size)
    var previous = -1
    pitches.forEachIndexed { index, pitch ->
        if (pitch == null) return@forEachIndexed
        for (gap in previous + 1..index) {
            val from = if (previous < 0) pitch else filled[previous]
            val fraction = if (previous < 0) 1f else (gap - previous).toFloat() / (index - previous)
            filled[gap] = from + (pitch - from) * fraction
        }
        previous = index
    }
    for (gap in previous + 1..pitches.lastIndex) filled[gap] = filled[previous.coerceAtLeast(0)]
    return filled.toList()
}

private const val FEWEST_PITCHES = 3
private const val SMALLEST_VOICE_RANGE = 1.5f

/** An octave, because rain and wind wander a few semitones without sounding any different. */
private const val SOUND_RANGE = 12f

/** The share of moments with a voice in them that makes a recording speech. */
private const val SPOKEN_SHARE = .25f
