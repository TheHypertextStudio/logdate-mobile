@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.logdate.client.media.audio.transcription

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPCMBuffer
import platform.Foundation.NSURL
import kotlin.math.abs

/** Reads a saved recording in pieces of less than a minute, each ending at a quiet moment. */
internal class IosRecordingReader(
    recording: NSURL,
) {
    private val file = AVAudioFile(forReading = recording, error = null)
    private val framesPerSecond = file.processingFormat.sampleRate

    /** The piece that starts at [fromMs], or null at the end of the recording. */
    fun pieceFrom(fromMs: Long): RecordingPiece<AVAudioPCMBuffer>? {
        val start = (fromMs * framesPerSecond / 1_000).toLong()
        val left = file.length - start
        if (left < framesPerSecond * SHORTEST_SECONDS) return null
        val wanted = minOf(left, (framesPerSecond * LONGEST_SECONDS).toLong()).toUInt()
        val buffer = AVAudioPCMBuffer(pCMFormat = file.processingFormat, frameCapacity = wanted)
        file.framePosition = start
        check(file.readIntoBuffer(buffer, frameCount = wanted, error = null)) { "Could not read the recording" }
        if (buffer.frameLength == 0u) return null
        if (left > wanted.toLong()) buffer.endWhereQuiet()
        val end = start + buffer.frameLength.toLong()
        return RecordingPiece(startMs = fromMs, endMs = (end * 1_000 / framesPerSecond).toLong(), audio = buffer)
    }

    /** Drops the end of this piece from its last quiet moment on. The next piece starts there. */
    private fun AVAudioPCMBuffer.endWhereQuiet() {
        val samples = floatChannelData?.get(0) ?: return
        val step = (framesPerSecond * LOUDNESS_STEP_SECONDS).toInt()
        val loudness = List(frameLength.toInt() / step) { samples.loudness(from = it * step, count = step) }
        val earliest = (EARLIEST_CUT_SECONDS / LOUDNESS_STEP_SECONDS).toInt()
        if (earliest > loudness.lastIndex) return
        frameLength = (quietestAfter(first = earliest, loudness = loudness) * step + step / 2).toUInt()
    }

    private fun CPointer<FloatVar>.loudness(
        from: Int,
        count: Int,
    ): Float {
        var sum = 0f
        for (index in from until from + count) sum += abs(this[index])
        return sum / count
    }

    private companion object {
        const val LONGEST_SECONDS = 55.0
        const val EARLIEST_CUT_SECONDS = 40.0
        const val LOUDNESS_STEP_SECONDS = 0.2

        /** Too short to hold a word. */
        const val SHORTEST_SECONDS = 0.1
    }
}
