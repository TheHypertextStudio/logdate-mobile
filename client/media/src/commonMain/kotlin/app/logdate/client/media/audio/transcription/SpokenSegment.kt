package app.logdate.client.media.audio.transcription

/** The sample rate speech models listen at. */
const val SPEECH_SAMPLE_RATE = 16_000

/** One run of speech the voice detector cut from a recording, starting [startSample] samples into it. */
class SpokenSegment(
    private val startSample: Long,
    val samples: FloatArray,
) {
    constructor(startSample: Int, samples: FloatArray) : this(startSample.toLong(), samples)

    /** Where this speech ends in the recording. */
    val endMs: Long get() = millis(startSample + samples.size)

    /** Places the recognized [text] where it was spoken, or returns null when nothing was recognized. */
    fun timed(text: String): TimedUtterance? =
        text.takeIf(String::isNotBlank)?.let {
            TimedUtterance(text = it, startMs = millis(startSample), endMs = endMs)
        }

    private fun millis(sample: Long): Long = sample * 1_000 / SPEECH_SAMPLE_RATE
}
