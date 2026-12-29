package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.transcription.SpokenSegment
import app.logdate.client.media.audio.transcription.TimedTranscriptBuilder
import app.logdate.client.media.audio.transcription.TimedUtterance
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

internal data class OnlineDecodeSnapshot(
    val text: String,
    val tokens: List<String>,
    val timestamps: List<Float>,
)

internal interface LiveStreamHandle {
    fun acceptWaveform(
        samples: FloatArray,
        sampleRate: Int,
    )

    fun inputFinished()

    fun release()
}

internal interface LiveStreamBackend {
    fun isReady(stream: LiveStreamHandle): Boolean

    fun decode(stream: LiveStreamHandle)

    fun getResult(stream: LiveStreamHandle): OnlineDecodeSnapshot

    fun isEndpoint(stream: LiveStreamHandle): Boolean

    fun reset(stream: LiveStreamHandle)
}

internal interface LiveVadBackend {
    fun acceptWaveform(samples: FloatArray)

    fun isSpeechDetected(): Boolean

    fun isEmpty(): Boolean

    fun front(): SpokenSegment

    fun pop()

    fun flush()
}

internal data class RefinedClauseResult(
    val text: String,
    val tokens: List<String>,
    val timestamps: List<Float>,
)

internal interface RollingClauseRefiner {
    val isAvailable: Boolean

    suspend fun refine(samples: FloatArray): RefinedClauseResult?
}

internal data class PendingClauseRefinement(
    val clauseId: Long,
    val startMs: Long,
    val durationMs: Long,
    val samples: FloatArray,
)

/**
 * Decoupled dual-loop live decoder:
 * - Loop 1 gates raw PCM with `SileroVad.isSpeechDetected()` plus a 250ms pre-roll
 *   ring and feeds `OnlineStream` frame-synchronously for sub-200ms draft words.
 *   When speech stops, it injects 600ms of zeroed tail frames so `OnlineStream`
 *   hits its endpoint rule without decoding background silence.
 * - Loop 2 drains completed `Vad.front()` segments in parallel and sends each
 *   clause immediately to [RollingClauseRefiner] (Parakeet TDT) on a background
 *   worker so earlier clauses refine in place while the speaker keeps talking.
 */
internal class SherpaOnnxLiveDecoder(
    private val streamBackend: LiveStreamBackend,
    private val vadBackend: LiveVadBackend,
    private val accumulator: TranscriptAccumulator,
    private val terminalizer: TranscriptionSessionTerminalizer,
    private val refiner: RollingClauseRefiner? = null,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    // Serializes accumulator mutations and progress emissions so a slower streaming
    // draft snapshot cannot overwrite a newer refined clause from the worker loop.
    private val accumulatorMutex = Mutex()
    private val preRollRing = FloatArray(PRE_ROLL_SAMPLES)
    private var preRollWritePos = 0
    private var preRollCount = 0

    private var wasSpeechDetected = false
    private var totalInputSamples = 0L
    private var streamAcceptedSamples = 0L
    private var activeClauseId: Long? = null
    private var activeClauseStartSample = 0L
    private val pendingDraftClauseIds = ArrayDeque<Long>()

    private var refinementChannel: Channel<PendingClauseRefinement>? = null
    private var refinementWorker: Job? = null
    private val inFlightRefinements = AtomicInteger(0)

    /** Fallback utterance buffer retained only when rolling refinement cannot run. */
    private var utterancePcmBuffer: ArrayList<FloatArray> = ArrayList()
    private var bufferedSampleCount: Long = 0L
    private var bufferOverflowed = false

    val hasRefinementUtterances: Boolean
        get() = !bufferOverflowed && utterancePcmBuffer.isNotEmpty()

    val hasInFlightRefinements: Boolean
        get() = inFlightRefinements.get() > 0

    fun startRefinementWorker(scope: CoroutineScope) {
        if (refinementWorker?.isActive == true) return
        val channel = Channel<PendingClauseRefinement>(capacity = REFINEMENT_QUEUE_CAPACITY)
        refinementChannel = channel
        refinementWorker =
            scope.launch(Dispatchers.Default) {
                for (item in channel) {
                    try {
                        val activeRefiner = refiner ?: continue
                        val refined = activeRefiner.refine(item.samples)
                        if (refined != null && refined.text.isNotBlank()) {
                            val utterance =
                                TimedTranscriptBuilder.buildUtterance(
                                    text = refined.text,
                                    utteranceStartMs = item.startMs,
                                    utteranceConsumedMs = item.durationMs,
                                    tokens = refined.tokens,
                                    timestampsSeconds = refined.timestamps,
                                )
                            val remaining = (inFlightRefinements.decrementAndGet()).coerceAtLeast(0)
                            accumulatorMutex.withLock {
                                accumulator.replaceWithRefinedClause(
                                    clauseId = item.clauseId,
                                    refinedText = refined.text,
                                    utterance = utterance,
                                    nowMs = nowMs(),
                                )
                                terminalizer.progress(buildProgressResult(isRefining = remaining > 0))
                            }
                        } else {
                            val remaining = inFlightRefinements.decrementAndGet().coerceAtLeast(0)
                            if (remaining == 0) {
                                accumulatorMutex.withLock {
                                    accumulator.settleAllPending()
                                    terminalizer.progress(buildProgressResult(isRefining = false))
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        inFlightRefinements.decrementAndGet()
                        throw e
                    } catch (e: Exception) {
                        Napier.w("Rolling clause refinement failed; keeping streaming draft", e)
                        val remaining = inFlightRefinements.decrementAndGet().coerceAtLeast(0)
                        if (remaining == 0) {
                            accumulatorMutex.withLock {
                                accumulator.settleAllPending()
                                terminalizer.progress(buildProgressResult(isRefining = false))
                            }
                        }
                    }
                }
            }
    }

    suspend fun drainRefinementWorker() {
        refinementChannel?.close()
        refinementWorker?.join()
        refinementChannel = null
        refinementWorker = null
        inFlightRefinements.set(0)
    }

    fun cancelRefinementWorker() {
        refinementChannel?.close()
        refinementWorker?.cancel()
        refinementChannel = null
        refinementWorker = null
        inFlightRefinements.set(0)
    }

    fun resetTiming() {
        preRollWritePos = 0
        preRollCount = 0
        wasSpeechDetected = false
        totalInputSamples = 0L
        streamAcceptedSamples = 0L
        activeClauseId = null
        activeClauseStartSample = 0L
        pendingDraftClauseIds.clear()
    }

    fun advanceStreamTiming() {
        streamAcceptedSamples = 0L
        activeClauseId = null
    }

    fun takeRefinementUtterances(): List<FloatArray> {
        val utterances = utterancePcmBuffer
        utterancePcmBuffer = ArrayList()
        bufferedSampleCount = 0L
        return utterances
    }

    fun clearRefinementBuffer() {
        utterancePcmBuffer.clear()
        bufferedSampleCount = 0L
        bufferOverflowed = false
    }

    /** Processes one live microphone frame through both streaming and clause-refinement loops. */
    suspend fun processSamples(
        stream: LiveStreamHandle,
        samples: FloatArray,
    ) {
        if (samples.isEmpty()) return
        val frameStartSample = totalInputSamples
        totalInputSamples += samples.size.toLong()

        vadBackend.acceptWaveform(samples)
        val speechDetected = vadBackend.isSpeechDetected()

        if (speechDetected) {
            if (!wasSpeechDetected) {
                val preRoll = drainPreRoll()
                activeClauseStartSample = (frameStartSample - preRoll.size).coerceAtLeast(0L)
                if (activeClauseId == null) {
                    activeClauseId = accumulatorMutex.withLock { accumulator.nextClauseId() }
                }
                if (preRoll.isNotEmpty()) {
                    acceptWaveform(stream, preRoll)
                }
            }
            acceptWaveform(stream, samples)
            decodeAndEmitLive(stream)
        } else {
            if (wasSpeechDetected) {
                injectSilenceTailAndEndpoint(stream)
            }
            appendPreRoll(samples)
        }
        wasSpeechDetected = speechDetected

        drainVadSegments()
    }

    /** Flushes trailing VAD segments and commits any remaining draft tokens on recording stop. */
    suspend fun flushOnStop(stream: LiveStreamHandle) {
        vadBackend.flush()
        drainVadSegments()

        stream.inputFinished()
        while (streamBackend.isReady(stream)) {
            streamBackend.decode(stream)
        }
        val finalResult = streamBackend.getResult(stream)
        if (finalResult.text.isNotBlank()) {
            commitDraft(finalResult)
        }
    }

    private suspend fun injectSilenceTailAndEndpoint(stream: LiveStreamHandle) {
        var remaining = SILENCE_TAIL_SAMPLES
        while (remaining > 0) {
            val chunkLen = remaining.coerceAtMost(SILENCE_CHUNK.size)
            val chunk = if (chunkLen == SILENCE_CHUNK.size) SILENCE_CHUNK else FloatArray(chunkLen)
            acceptWaveform(stream, chunk)
            while (streamBackend.isReady(stream)) {
                streamBackend.decode(stream)
            }
            if (streamBackend.isEndpoint(stream)) {
                val result = streamBackend.getResult(stream)
                if (result.text.isNotBlank()) {
                    commitDraft(result)
                }
                streamBackend.reset(stream)
                streamAcceptedSamples = 0L
                return
            }
            remaining -= chunkLen
        }
        val result = streamBackend.getResult(stream)
        if (result.text.isNotBlank()) {
            commitDraft(result)
        }
        streamBackend.reset(stream)
        streamAcceptedSamples = 0L
    }

    private suspend fun decodeAndEmitLive(stream: LiveStreamHandle) {
        while (streamBackend.isReady(stream)) {
            streamBackend.decode(stream)
        }
        val result = streamBackend.getResult(stream)
        if (streamBackend.isEndpoint(stream)) {
            if (result.text.isNotBlank()) {
                commitDraft(result, emit = true)
            }
            streamAcceptedSamples = 0L
            streamBackend.reset(stream)
        } else if (result.text.isNotBlank()) {
            val clauseId =
                activeClauseId ?: accumulatorMutex.withLock { accumulator.nextClauseId() }.also {
                    activeClauseId = it
                }
            val startMs = samplesToMs(activeClauseStartSample)
            accumulatorMutex.withLock {
                accumulator.updateStreamingTail(
                    clauseId = clauseId,
                    text = result.text,
                    startMs = startMs,
                    nowMs = nowMs(),
                )
                terminalizer.progress(buildProgressResult(isRefining = inFlightRefinements.get() > 0))
            }
        }
    }

    private suspend fun commitDraft(
        result: OnlineDecodeSnapshot,
        emit: Boolean = false,
    ): TranscriptionResult.Success {
        val clauseId =
            activeClauseId ?: accumulatorMutex.withLock { accumulator.nextClauseId() }
        val startMs = samplesToMs(activeClauseStartSample)
        val consumedMs = samplesToMs(streamAcceptedSamples)
        val utterance =
            TimedTranscriptBuilder.buildUtterance(
                text = result.text,
                utteranceStartMs = startMs,
                utteranceConsumedMs = consumedMs,
                tokens = result.tokens,
                timestampsSeconds = result.timestamps,
            )
        val willRefine = refiner?.isAvailable == true && refinementChannel != null
        pendingDraftClauseIds.addLast(clauseId)
        activeClauseId = null
        streamAcceptedSamples = 0L
        return accumulatorMutex.withLock {
            accumulator.commitDraftClause(
                clauseId = clauseId,
                text = result.text,
                utterance = utterance,
                willRefine = willRefine,
                nowMs = nowMs(),
            )
            buildProgressResult(isRefining = willRefine || inFlightRefinements.get() > 0).also { emission ->
                if (emit) terminalizer.progress(emission)
            }
        }
    }

    private suspend fun drainVadSegments() {
        while (!vadBackend.isEmpty()) {
            val segment = vadBackend.front()
            vadBackend.pop()
            val samples = segment.samples
            if (samples.isEmpty()) continue

            val channel = refinementChannel
            if (refiner?.isAvailable == true && channel != null) {
                val clauseId =
                    pendingDraftClauseIds.removeFirstOrNull()
                        ?: activeClauseId
                        ?: accumulatorMutex.withLock { accumulator.nextClauseId() }
                val durationMs = samplesToMs(samples.size.toLong())
                val startMs = (segment.endMs - durationMs).coerceAtLeast(0L)
                val item =
                    PendingClauseRefinement(
                        clauseId = clauseId,
                        startMs = startMs,
                        durationMs = durationMs,
                        samples = samples,
                    )
                if (channel.trySend(item).isSuccess) {
                    inFlightRefinements.incrementAndGet()
                } else {
                    Napier.w("Refinement queue full; keeping streaming draft for clause $clauseId")
                }
            } else {
                bufferUtteranceForRefinement(samples)
            }
        }
    }

    fun bufferUtteranceForRefinement(samples: FloatArray) {
        if (bufferOverflowed || samples.isEmpty()) return
        if (bufferedSampleCount + samples.size > MAX_BUFFERED_SAMPLES) {
            Napier.w("Refinement buffer exceeded ${MAX_BUFFERED_SAMPLES / SherpaOnnxRecognizerProvider.SAMPLE_RATE}s; dropping")
            utterancePcmBuffer.clear()
            bufferedSampleCount = 0L
            bufferOverflowed = true
            return
        }
        utterancePcmBuffer += samples.copyOf()
        bufferedSampleCount += samples.size
    }

    fun acceptWaveform(
        stream: LiveStreamHandle,
        samples: FloatArray,
    ) {
        if (samples.isEmpty()) return
        stream.acceptWaveform(samples, SherpaOnnxRecognizerProvider.SAMPLE_RATE)
        streamAcceptedSamples += samples.size.toLong()
    }

    private fun buildProgressResult(isRefining: Boolean): TranscriptionResult.Success =
        TranscriptionResult.Success(
            text = accumulator.build(),
            timedTranscript = accumulator.buildTimedTranscript(),
            isFinal = false,
            isRefining = isRefining,
            liveFrame = accumulator.buildLiveFrame(),
        )

    private fun appendPreRoll(samples: FloatArray) {
        for (sample in samples) {
            preRollRing[preRollWritePos] = sample
            preRollWritePos = (preRollWritePos + 1) % PRE_ROLL_SAMPLES
            if (preRollCount < PRE_ROLL_SAMPLES) preRollCount++
        }
    }

    private fun drainPreRoll(): FloatArray {
        if (preRollCount == 0) return floatArrayOf()
        val out = FloatArray(preRollCount)
        val start = if (preRollCount < PRE_ROLL_SAMPLES) 0 else preRollWritePos
        for (i in 0 until preRollCount) {
            out[i] = preRollRing[(start + i) % PRE_ROLL_SAMPLES]
        }
        preRollWritePos = 0
        preRollCount = 0
        return out
    }

    private fun samplesToMs(sampleCount: Long): Long = ((sampleCount * 1000L) / SherpaOnnxRecognizerProvider.SAMPLE_RATE).coerceAtLeast(0L)

    companion object {
        const val PRE_ROLL_SAMPLES = 4_000
        const val SILENCE_TAIL_SAMPLES = 9_600
        private const val REFINEMENT_QUEUE_CAPACITY = 64
        private val SILENCE_CHUNK = FloatArray(512)
        private const val MAX_BUFFERED_SAMPLES = 15L * 60 * SherpaOnnxRecognizerProvider.SAMPLE_RATE
    }
}
