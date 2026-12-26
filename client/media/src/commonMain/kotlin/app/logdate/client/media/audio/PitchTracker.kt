package app.logdate.client.media.audio

import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How high a moment of a recording sounds.
 *
 * @property semitones the pitch above a low A.
 * @property isVoice whether it is the pitch of a voice, or of an instrument in the same range. Otherwise
 * it is only how high the sound is overall: low for waves and traffic, high for birds and rain.
 */
data class HeardPitch(
    val semitones: Float,
    val isVoice: Boolean,
)

/**
 * One pitch for a stretch of a recording in which all of these were heard. A voice counts over the other
 * sounds once a third of the stretch has one, because speech is full of gaps.
 */
fun List<HeardPitch>.together(): HeardPitch? {
    if (isEmpty()) return null
    val isVoice = count { it.isVoice } * 3 >= size
    return HeardPitch(filter { it.isVoice == isVoice }.map { it.semitones }.average().toFloat(), isVoice)
}

/**
 * Hears how high the sound is in raw audio.
 *
 * Feed it a recording one mono sample at a time. Every [everyMs] it looks at a short stretch and calls
 * [onPitch] with its pitch, or null when it is quiet. It keeps only that stretch, so a recording of any
 * length costs the same memory.
 *
 * A voice's pitch is far below 8 kHz, so audio is averaged down to about that first. The stretch is then
 * compared with itself at each possible period of a voice, and the first strong match wins. When nothing
 * matches, the pitch comes from how often the full-rate sound crosses zero, which any sound has.
 */
class PitchTracker(
    private val sampleRate: Int,
    everyMs: Int = SHORTEST_STEP_MS,
    private val onPitch: (HeardPitch?) -> Unit,
) {
    private val merged = (sampleRate / WORKING_RATE).coerceAtLeast(1)
    private val rate = sampleRate.toFloat() / merged
    private val shortestPeriod = (rate / HIGHEST_HZ).roundToInt().coerceAtLeast(2)
    private val longestPeriod = (rate / LOWEST_HZ).roundToInt().coerceAtLeast(shortestPeriod + 2)
    private val compared = (rate * COMPARED_SECONDS).roundToInt().coerceAtLeast(1)
    private val stretch = FloatArray(compared + longestPeriod + 1)
    private val match = FloatArray(longestPeriod + 2)
    private val step = maxOf((rate * everyMs / 1000f).roundToInt(), stretch.size)

    private var sum = 0f
    private var summed = 0
    private var position = 0
    private var crossings = 0
    private var previous = 0f

    /** Adds one mono sample, from -1 to 1. */
    fun add(sample: Float) {
        if (position < stretch.size) {
            if (sample >= 0f != previous >= 0f) crossings++
            previous = sample
        }
        sum += sample
        if (++summed < merged) return
        if (position < stretch.size) stretch[position] = sum / merged
        sum = 0f
        summed = 0
        position++
        if (position == stretch.size) {
            onPitch(pitchOfStretch())
            crossings = 0
        }
        if (position >= step) position = 0
    }

    private fun pitchOfStretch(): HeardPitch? {
        var energy = 0f
        for (sample in stretch) energy += sample * sample
        if (sqrt(energy / stretch.size) < QUIETEST_SOUND) return null
        val overall = crossings / 2f / (stretch.size * merged / sampleRate.toFloat())
        // A bird or a whistle repeats as neatly as a voice does, only far higher.
        val voice = if (overall < HIGHEST_OVERALL_VOICE_HZ) voiceHertz() else null
        return when {
            voice != null -> HeardPitch(semitones(voice), isVoice = true)
            overall > 0f -> HeardPitch(semitones(overall), isVoice = false)
            else -> null
        }
    }

    private fun voiceHertz(): Float? {
        for (period in shortestPeriod - 1..longestPeriod + 1) {
            var alike = 0f
            var total = 0f
            for (index in 0 until compared) {
                val now = stretch[index]
                val later = stretch[index + period.coerceAtMost(longestPeriod)]
                alike += now * later
                total += now * now + later * later
            }
            match[period] = if (total > 0f) 2f * alike / total else 0f
        }
        // Neighbors of a sample always resemble it, so skip ahead to where the resemblance has ended once.
        var from = shortestPeriod
        while (from < longestPeriod && match[from] > 0f && match[from] <= match[from - 1]) from++
        var best = 0f
        for (period in from..longestPeriod) if (isPeak(period)) best = maxOf(best, match[period])
        if (best < CLEAREST_NOISE) return null
        for (period in from..longestPeriod) {
            if (isPeak(period) && match[period] >= best * FIRST_STRONG_MATCH) return rate / exactPeriod(period)
        }
        return null
    }

    private fun isPeak(period: Int) = match[period] >= match[period - 1] && match[period] >= match[period + 1]

    /** The period between whole samples, from the curve through a peak and its neighbors. */
    private fun exactPeriod(period: Int): Float {
        val before = match[period - 1]
        val after = match[period + 1]
        val bend = before - 2f * match[period] + after
        return if (bend == 0f) period.toFloat() else period + (before - after) / (2f * bend)
    }

    companion object {
        /** The most often a voice needs to be heard to follow a sentence. */
        const val SHORTEST_STEP_MS = 45

        private const val WORKING_RATE = 8_000
        private const val LOWEST_HZ = 65f
        private const val HIGHEST_HZ = 500f
        private const val HIGHEST_OVERALL_VOICE_HZ = 2_000f
        private const val COMPARED_SECONDS = .025f
        private const val QUIETEST_SOUND = .004f
        private const val CLEAREST_NOISE = .6f
        private const val FIRST_STRONG_MATCH = .9f
        private const val LOW_A_HZ = 55f

        internal fun semitones(hertz: Float): Float = 12f * ln(hertz / LOW_A_HZ) / ln(2f)
    }
}
