package app.logdate.client.media.audio.sherpa.internal

import app.logdate.client.media.audio.transcription.SpokenSegment
import app.logdate.client.media.audio.transcription.TranscriptAccumulator
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionSessionTerminalizer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DualPassLiveCoordinatorTest {
    @Test
    fun emitsLivePartialsDuringContinuousSpeechBeforeVadSegmentsPop() =
        runTest {
            val emissions = mutableListOf<TranscriptionResult>()
            val terminalizer = TranscriptionSessionTerminalizer { emissions += it }
            terminalizer.begin()
            val streamBackend = FakeStreamBackend(liveText = "their going to las vegas")
            val vadBackend = FakeVadBackend(speechActive = true)
            val coordinator =
                DualPassLiveCoordinator(
                    streamBackend = streamBackend,
                    vadBackend = vadBackend,
                    accumulator = TranscriptAccumulator(),
                    terminalizer = terminalizer,
                    nowMs = { 100L },
                )
            val stream = FakeStreamHandle()

            coordinator.processSamples(stream, FloatArray(512) { 0.1f })

            assertTrue(vadBackend.segments.isEmpty())
            val progress = emissions.filterIsInstance<TranscriptionResult.Success>().lastOrNull()
            assertNotNull(progress)
            assertEquals("their going to las vegas", progress.text)
            assertEquals(
                TranscriptTokenPhase.STREAMING,
                progress.liveFrame
                    ?.clauses
                    ?.single()
                    ?.phase,
            )
            assertTrue(stream.acceptedSamples >= 512)
        }

    @Test
    fun silenceTailEndpointsAndBackgroundRefinerReplacesEarlierClauseInPlace() =
        runTest {
            val emissions = mutableListOf<TranscriptionResult>()
            val terminalizer = TranscriptionSessionTerminalizer { emissions += it }
            terminalizer.begin()
            val streamBackend = FakeStreamBackend(liveText = "their going to las vegas")
            val vadBackend = FakeVadBackend(speechActive = true)
            val refiner =
                object : RollingClauseRefiner {
                    override val isAvailable: Boolean = true

                    override suspend fun refine(samples: FloatArray): RefinedClauseResult =
                        RefinedClauseResult(
                            text = "They're going to Las Vegas.",
                            tokens = listOf("▁They're", "▁going", "▁to", "▁Las", "▁Vegas", "."),
                            timestamps = listOf(0.0f, 0.2f, 0.4f, 0.55f, 0.8f, 1.0f),
                        )
                }
            val coordinator =
                DualPassLiveCoordinator(
                    streamBackend = streamBackend,
                    vadBackend = vadBackend,
                    accumulator = TranscriptAccumulator(),
                    terminalizer = terminalizer,
                    refiner = refiner,
                    nowMs = { 500L },
                )
            coordinator.startRefinementWorker(this)
            val stream = FakeStreamHandle()

            coordinator.processSamples(stream, FloatArray(512) { 0.2f })
            vadBackend.speechActive = false
            vadBackend.segments.addLast(SpokenSegment(0, FloatArray(16_000) { 0.2f }))
            streamBackend.endpointOnResetOrTail = true
            coordinator.processSamples(stream, FloatArray(512) { 0f })

            vadBackend.speechActive = true
            streamBackend.liveText = "and then home"
            streamBackend.endpointOnResetOrTail = false
            coordinator.processSamples(stream, FloatArray(512) { 0.15f })

            coordinator.drainRefinementWorker()

            val latest = emissions.filterIsInstance<TranscriptionResult.Success>().last()
            assertEquals("They're going to Las Vegas. and then home", latest.text)
            val clauses = assertNotNull(latest.liveFrame).clauses
            assertEquals(2, clauses.size)
            assertEquals(TranscriptTokenPhase.SETTLED, clauses[0].phase)
            assertEquals(TranscriptTokenPhase.STREAMING, clauses[1].phase)
            assertEquals("their", clauses[0].tokens.first().revisedFromText)
            assertFalse(coordinator.hasRefinementUtterances)
        }

    @Test
    fun retainsFallbackUtteranceBufferWhenRollingRefinerUnavailable() =
        runTest {
            val terminalizer = TranscriptionSessionTerminalizer { }
            terminalizer.begin()
            val vadBackend = FakeVadBackend(speechActive = false)
            vadBackend.segments.addLast(SpokenSegment(0, FloatArray(1_600) { 0.1f }))
            val coordinator =
                DualPassLiveCoordinator(
                    streamBackend = FakeStreamBackend(liveText = ""),
                    vadBackend = vadBackend,
                    accumulator = TranscriptAccumulator(),
                    terminalizer = terminalizer,
                    refiner = null,
                    nowMs = { 10L },
                )

            coordinator.processSamples(FakeStreamHandle(), FloatArray(512) { 0f })

            assertTrue(coordinator.hasRefinementUtterances)
            val buffered = coordinator.takeRefinementUtterances()
            assertEquals(1, buffered.size)
            assertEquals(1_600, buffered.single().size)
            assertFalse(coordinator.hasRefinementUtterances)
        }

    @Test
    fun preRollSamplesArePrependedOnSpeechOnset() =
        runTest {
            val terminalizer = TranscriptionSessionTerminalizer { }
            terminalizer.begin()
            val vadBackend = FakeVadBackend(speechActive = false)
            val stream = FakeStreamHandle()
            val coordinator =
                DualPassLiveCoordinator(
                    streamBackend = FakeStreamBackend(liveText = "hello"),
                    vadBackend = vadBackend,
                    accumulator = TranscriptAccumulator(),
                    terminalizer = terminalizer,
                    nowMs = { 10L },
                )

            coordinator.processSamples(stream, FloatArray(512) { 0.01f })
            assertEquals(0L, stream.acceptedSamples)

            vadBackend.speechActive = true
            coordinator.processSamples(stream, FloatArray(512) { 0.2f })
            assertEquals(1_024L, stream.acceptedSamples)
        }

    private class FakeStreamHandle : LiveStreamHandle {
        var acceptedSamples = 0L

        override fun acceptWaveform(
            samples: FloatArray,
            sampleRate: Int,
        ) {
            acceptedSamples += samples.size
        }

        override fun inputFinished() = Unit

        override fun release() = Unit
    }

    private class FakeStreamBackend(
        var liveText: String,
    ) : LiveStreamBackend {
        var endpointOnResetOrTail = false

        override fun isReady(stream: LiveStreamHandle): Boolean = false

        override fun decode(stream: LiveStreamHandle) = Unit

        override fun getResult(stream: LiveStreamHandle): OnlineDecodeSnapshot =
            OnlineDecodeSnapshot(
                text = liveText,
                tokens = emptyList(),
                timestamps = emptyList(),
            )

        override fun isEndpoint(stream: LiveStreamHandle): Boolean = endpointOnResetOrTail

        override fun reset(stream: LiveStreamHandle) {
            endpointOnResetOrTail = false
        }
    }

    private class FakeVadBackend(
        var speechActive: Boolean,
    ) : LiveVadBackend {
        val segments = ArrayDeque<SpokenSegment>()

        override fun acceptWaveform(samples: FloatArray) = Unit

        override fun isSpeechDetected(): Boolean = speechActive

        override fun isEmpty(): Boolean = segments.isEmpty()

        override fun front(): SpokenSegment = segments.first()

        override fun pop() {
            segments.removeFirst()
        }

        override fun flush() = Unit
    }
}
