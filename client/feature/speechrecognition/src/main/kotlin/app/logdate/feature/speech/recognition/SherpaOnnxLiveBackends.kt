package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.sherpa.internal.LiveStreamBackend
import app.logdate.client.media.audio.sherpa.internal.LiveStreamHandle
import app.logdate.client.media.audio.sherpa.internal.LiveVadBackend
import app.logdate.client.media.audio.sherpa.internal.OnlineDecodeSnapshot
import app.logdate.client.media.audio.sherpa.internal.RefinedClauseResult
import app.logdate.client.media.audio.sherpa.internal.RollingClauseRefiner
import app.logdate.client.media.audio.transcription.SpokenSegment
import com.k2fsa.sherpa.onnx.OnlineRecognizerResult
import com.k2fsa.sherpa.onnx.OnlineStream

internal class SherpaOnnxStreamHandle(
    val stream: OnlineStream,
) : LiveStreamHandle {
    override fun acceptWaveform(
        samples: FloatArray,
        sampleRate: Int,
    ) = stream.acceptWaveform(samples, sampleRate)

    override fun inputFinished() = stream.inputFinished()

    override fun release() = stream.release()
}

internal class SherpaOnnxStreamBackend(
    private val provider: SherpaOnnxRecognizerProvider,
) : LiveStreamBackend {
    override fun isReady(stream: LiveStreamHandle): Boolean = provider.isReady((stream as SherpaOnnxStreamHandle).stream)

    override fun decode(stream: LiveStreamHandle) = provider.decode((stream as SherpaOnnxStreamHandle).stream)

    override fun getResult(stream: LiveStreamHandle): OnlineDecodeSnapshot =
        provider.getResult((stream as SherpaOnnxStreamHandle).stream).toSnapshot()

    override fun isEndpoint(stream: LiveStreamHandle): Boolean = provider.isEndpoint((stream as SherpaOnnxStreamHandle).stream)

    override fun reset(stream: LiveStreamHandle) = provider.reset((stream as SherpaOnnxStreamHandle).stream)

    private fun OnlineRecognizerResult.toSnapshot(): OnlineDecodeSnapshot =
        OnlineDecodeSnapshot(
            text = text,
            tokens = tokens.toList(),
            timestamps = timestamps.toList(),
        )
}

internal class SherpaOnnxVadBackend(
    private val provider: SherpaOnnxVadProvider,
) : LiveVadBackend {
    override fun acceptWaveform(samples: FloatArray) = provider.acceptWaveform(samples)

    override fun isSpeechDetected(): Boolean = provider.isSpeechDetected()

    override fun isEmpty(): Boolean = provider.isEmpty()

    override fun front(): SpokenSegment {
        val segment = provider.front()
        return SpokenSegment(segment.start, segment.samples.copyOf())
    }

    override fun pop() = provider.pop()

    override fun flush() = provider.flush()
}

internal class ParakeetRollingRefiner(
    private val provider: SherpaOnnxOfflineRecognizerProvider,
) : RollingClauseRefiner {
    override val isAvailable: Boolean
        get() = provider.isAvailable

    override suspend fun refine(samples: FloatArray): RefinedClauseResult? {
        if (!provider.ensureInitialized()) return null
        val result = provider.transcribe(samples) ?: return null
        return RefinedClauseResult(
            text = result.text,
            tokens = result.tokens.toList(),
            timestamps = result.timestamps.toList(),
        )
    }
}
