package app.logdate.feature.speech.recognition

import app.logdate.client.media.audio.sherpa.internal.DualPassLiveCoordinator
import app.logdate.client.media.audio.sherpa.internal.LiveStreamBackend
import app.logdate.client.media.audio.sherpa.internal.LiveStreamHandle
import app.logdate.client.media.audio.sherpa.internal.LiveVadBackend
import app.logdate.client.media.audio.sherpa.internal.OnlineDecodeSnapshot
import app.logdate.client.media.audio.transcription.SpokenSegment
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class SherpaOnnxLiveDecoderTest {
    @Test
    fun `android speech service delegates live transcription to DualPassLiveCoordinator`() =
        runBlocking {
            val emissions = mutableListOf<TranscriptionResult>()
            val terminalizer = TranscriptionSessionTerminalizer { emissions += it }
            terminalizer.begin()
            val coordinator =
                DualPassLiveCoordinator(
                    streamBackend =
                        object : LiveStreamBackend {
                            override fun isReady(stream: LiveStreamHandle): Boolean = false

                            override fun decode(stream: LiveStreamHandle) = Unit

                            override fun getResult(stream: LiveStreamHandle): OnlineDecodeSnapshot =
                                OnlineDecodeSnapshot("hello world", emptyList(), emptyList())

                            override fun isEndpoint(stream: LiveStreamHandle): Boolean = false

                            override fun reset(stream: LiveStreamHandle) = Unit
                        },
                    vadBackend =
                        object : LiveVadBackend {
                            override fun acceptWaveform(samples: FloatArray) = Unit

                            override fun isSpeechDetected(): Boolean = true

                            override fun isEmpty(): Boolean = true

                            override fun front(): SpokenSegment = error("No segment")

                            override fun pop() = Unit

                            override fun flush() = Unit
                        },
                    accumulator = TranscriptAccumulator(),
                    terminalizer = terminalizer,
                    nowMs = { 42L },
                )

            coordinator.processSamples(
                object : LiveStreamHandle {
                    override fun acceptWaveform(
                        samples: FloatArray,
                        sampleRate: Int,
                    ) = Unit

                    override fun inputFinished() = Unit

                    override fun release() = Unit
                },
                FloatArray(512) { 0.1f },
            )

            val latest = assertNotNull(emissions.filterIsInstance<TranscriptionResult.Success>().lastOrNull())
            assertEquals("hello world", latest.text)
        }
}
