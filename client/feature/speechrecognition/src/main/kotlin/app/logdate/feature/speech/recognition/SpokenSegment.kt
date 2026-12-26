package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.transcription.TimedUtterance

/** One run of speech the voice detector cut from a recording, starting [startSample] samples into it. */
internal class SpokenSegment(
    private val startSample: Int,
    val samples: FloatArray,
) {
    /** Where this speech ends in the recording. */
    val endMs: Long get() = millis(startSample.toLong() + samples.size)

    /** Places the recognized [text] where it was spoken, or returns null when nothing was recognized. */
    fun timed(text: String): TimedUtterance? =
        text.takeIf(String::isNotBlank)?.let {
            TimedUtterance(text = it, startMs = millis(startSample.toLong()), endMs = endMs)
        }

    private fun millis(sample: Long): Long = sample * 1_000 / SherpaOnnxVadProvider.SAMPLE_RATE
}
