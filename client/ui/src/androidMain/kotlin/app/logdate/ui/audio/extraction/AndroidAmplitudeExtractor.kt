package app.logdate.ui.audio.extraction

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import app.logdate.client.media.audio.PitchTracker
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.androidMediaFileResolver
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val PROGRESS_EMIT_INTERVAL = 32
private const val DEQUEUE_TIMEOUT_US = 10_000L
private const val PITCHES_PER_BUCKET = 6
private const val FULL_SCALE = 32_768.0

/**
 * Android implementation of AmplitudeExtractor using MediaExtractor and MediaCodec.
 *
 * Decodes audio files and computes RMS amplitude for each chunk, then
 * downsamples to the target sample count for waveform visualization. The voice's pitch is read in the
 * same pass.
 */
class AndroidAmplitudeExtractor(
    private val context: Context,
    private val mediaFiles: MediaFileResolver = androidMediaFileResolver(context),
) : AmplitudeExtractor {
    override suspend fun extractAmplitudes(
        uri: String,
        targetSampleCount: Int,
    ): List<SoundSample> = runDecode(uri, targetSampleCount, onProgress = null) ?: emptyList()

    override fun extractAmplitudesProgressively(
        uri: String,
        targetSampleCount: Int,
    ): Flow<List<SoundSample>> =
        flow {
            val finalResult =
                runDecode(uri, targetSampleCount) { snapshot ->
                    emit(snapshot)
                }
            emit(finalResult ?: emptyList())
        }.flowOn(Dispatchers.Default)

    /**
     * Runs the full decode pipeline once. If [onProgress] is provided, intermediate
     * normalized snapshots are emitted as decoding advances.
     *
     * Returns `null` only when the audio track or MIME type cannot be resolved.
     */
    private suspend fun runDecode(
        uri: String,
        targetSampleCount: Int,
        onProgress: (suspend (List<SoundSample>) -> Unit)?,
    ): List<SoundSample>? {
        if (targetSampleCount <= 0) return emptyList()
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return try {
            val path = mediaFiles.filePath(uri)
            if (path != null) {
                extractor.setDataSource(path)
            } else {
                extractor.setDataSource(context, Uri.parse(uri), null)
            }

            val audioTrackIndex =
                findAudioTrack(extractor) ?: run {
                    Napier.w { "No audio track found in $uri" }
                    return emptyList()
                }
            extractor.selectTrack(audioTrackIndex)

            val format = extractor.getTrackFormat(audioTrackIndex)
            val mimeType =
                format.getString(MediaFormat.KEY_MIME) ?: run {
                    Napier.w { "No MIME type found for audio track" }
                    return emptyList()
                }
            val durationUs =
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else {
                    -1L
                }

            val activeDecoder = MediaCodec.createDecoderByType(mimeType)
            decoder = activeDecoder
            activeDecoder.configure(format, null, null, 0)
            activeDecoder.start()

            val amplitudes =
                decodeAndExtractAmplitudes(
                    extractor = extractor,
                    decoder = activeDecoder,
                    durationUs = durationUs,
                    targetSampleCount = targetSampleCount,
                    onProgress = onProgress,
                )

            amplitudes
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e(e) { "Error extracting amplitudes from $uri" }
            emptyList()
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            extractor.release()
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("audio/") == true) {
                return i
            }
        }
        return null
    }

    /**
     * Decodes the audio and computes per-bucket RMS amplitudes in a single pass.
     *
     * Each output buffer from MediaCodec is assigned to a waveform bucket using
     * its presentation timestamp, so no intermediate sample list is accumulated.
     * Memory usage is O(targetSampleCount) regardless of audio length.
     *
     * When [onProgress] is non-null, an interim normalized snapshot is emitted every
     * [PROGRESS_EMIT_INTERVAL] output buffers — the waveform fills in from start to
     * end while decoding continues. Snapshots are taken from a copy so concurrent
     * accumulation can't corrupt them.
     */
    private suspend fun decodeAndExtractAmplitudes(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        durationUs: Long,
        targetSampleCount: Int,
        onProgress: (suspend (List<SoundSample>) -> Unit)?,
    ): List<SoundSample> {
        val bufferInfo = MediaCodec.BufferInfo()
        val waveform = DecodedWaveform(durationUs, targetSampleCount)
        var sawInputEOS = false
        var sawOutputEOS = false
        var buffersSinceEmit = 0

        while (!sawOutputEOS) {
            currentCoroutineContext().ensureActive()
            if (!sawInputEOS) sawInputEOS = feedDecoder(extractor, decoder)

            val outputBufferIndex = decoder.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
            if (outputBufferIndex < 0) continue
            sawOutputEOS = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val outputBuffer = decoder.getOutputBuffer(outputBufferIndex)
            if (outputBuffer != null && bufferInfo.size > 0) {
                waveform.add(outputBuffer, bufferInfo, decoder.outputFormat)
                buffersSinceEmit++
                if (onProgress != null && durationUs > 0 && buffersSinceEmit >= PROGRESS_EMIT_INTERVAL) {
                    buffersSinceEmit = 0
                    onProgress(waveform.buckets.snapshot())
                }
            }
            decoder.releaseOutputBuffer(outputBufferIndex, false)
        }

        return waveform.buckets.snapshot(final = true)
    }

    /** Hands the decoder the next piece of the file. Returns true once the file has ended. */
    private fun feedDecoder(
        extractor: MediaExtractor,
        decoder: MediaCodec,
    ): Boolean {
        val index = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
        if (index < 0) return false
        val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
        if (size < 0) {
            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    /**
     * Loudness and pitch gathered from decoded audio. It keeps one bucket for each bead, never the samples.
     */
    private class DecodedWaveform(
        private val durationUs: Long,
        private val targetSampleCount: Int,
    ) {
        val buckets = WaveformAmplitudeBuckets(targetSampleCount)
        private var buffersRead = 0L
        private var currentBucket = 0
        private var channels = 1
        private var pitch: PitchTracker? = null

        fun add(
            decoded: ByteBuffer,
            info: MediaCodec.BufferInfo,
            format: MediaFormat,
        ) {
            currentBucket = bucketAt(info.presentationTimeUs)
            val pitchTracker = pitch ?: trackPitch(format).also { pitch = it }

            decoded.order(ByteOrder.nativeOrder())
            decoded.position(info.offset)
            decoded.limit(info.offset + info.size)
            val samples = decoded.asShortBuffer()
            val sampleCount = info.size / 2
            var sumSquares = 0.0
            for (i in 0 until sampleCount) {
                val sample = samples.get().toDouble()
                sumSquares += sample * sample
                // One channel is enough to hear the pitch.
                if (i % channels == 0) pitchTracker.add((sample / FULL_SCALE).toFloat())
            }
            buckets.add(currentBucket, sumSquares, sampleCount)
            buffersRead++
        }

        private fun bucketAt(timeUs: Long): Int =
            if (durationUs > 0 && timeUs >= 0) {
                ((timeUs.toDouble() / durationUs) * targetSampleCount).toInt().coerceIn(0, targetSampleCount - 1)
            } else {
                (buffersRead % targetSampleCount).toInt()
            }

        private fun trackPitch(format: MediaFormat): PitchTracker {
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            // Six pitches for each bucket are plenty, so a long recording takes no longer to read.
            val everyMs = (durationUs / 1_000 / targetSampleCount / PITCHES_PER_BUCKET).toInt()
            return PitchTracker(
                sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                everyMs = maxOf(everyMs, PitchTracker.SHORTEST_STEP_MS),
            ) { heard -> heard?.let { buckets.addPitch(currentBucket, it) } }
        }
    }
}
