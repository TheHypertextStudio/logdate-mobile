package app.logdate.ui.audio.extraction

import app.logdate.client.media.audio.HeardPitch
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.soundLifts
import app.logdate.client.media.audio.together
import kotlin.math.sqrt

/** Bounded PCM accumulation shared by complete and progressive Android waveform decoding. */
internal class WaveformAmplitudeBuckets(
    sampleCount: Int,
) {
    private val sumSquares = DoubleArray(sampleCount)
    private val counts = LongArray(sampleCount)
    private val pitches = List(sampleCount) { mutableListOf<HeardPitch>() }
    private var highestBucket = 0

    fun add(
        index: Int,
        squaredSamples: Double,
        count: Int,
    ) {
        sumSquares[index] += squaredSamples
        counts[index] += count
        highestBucket = maxOf(highestBucket, index)
    }

    /** Adds a [pitch] heard during bucket [index]. */
    fun addPitch(
        index: Int,
        pitch: HeardPitch,
    ) {
        pitches[index] += pitch
    }

    /**
     * The recording so far. Its rise and fall come only with the [final] one, because its usual pitch
     * isn't known until all of it has been heard.
     */
    fun snapshot(final: Boolean = false): List<SoundSample> {
        val levels = levels(final)
        if (!final) return levels.map { SoundSample(it) }
        val lifts = soundLifts(pitches.map { it.together() })
        return levels.zip(lifts, ::SoundSample)
    }

    private fun levels(final: Boolean): List<Float> =
        sumSquares.indices.map { index ->
            if (counts[index] == 0L || (!final && index >= highestBucket)) {
                0f
            } else {
                // A fixed PCM scale keeps early geometry independent of later loud samples.
                val rms = sqrt(sumSquares[index] / counts[index]) / 32768.0
                sqrt(rms).toFloat().coerceIn(0f, 1f)
            }
        }
}
