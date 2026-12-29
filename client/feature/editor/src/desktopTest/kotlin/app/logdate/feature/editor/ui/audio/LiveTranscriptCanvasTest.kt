package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.transcription.LiveTranscriptClause
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.LiveTranscriptToken
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import app.logdate.ui.theme.LogDateTheme
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class LiveTranscriptCanvasTest {
    @Test
    fun `renders enhancing clause contour across light and dark recording views`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val frame = enhancingLiveFrame(baseMs = 1_000L)
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
                        ActiveRecordingDisplay(
                            audioLevels = List(48) { index -> if (index > 36) 0.72f else 0.25f },
                            recordingDuration = 18.seconds,
                            onRestart = {},
                            onPause = {},
                            onFinish = {},
                            liveTranscriptFrame = frame,
                            transcriptionText = frame.plainText,
                            transcriptionIsRefining = true,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(frame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-live-light.png")
        }

    @Test
    fun `renders dark mode enhancing clause contour and streaming tail`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val frame = enhancingLiveFrame(baseMs = 1_000L)
            setContent {
                LogDateTheme(darkTheme = true, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
                        ActiveRecordingDisplay(
                            audioLevels = List(48) { index -> if (index > 38) 0.85f else 0.30f },
                            recordingDuration = 24.seconds,
                            onRestart = {},
                            onPause = {},
                            onFinish = {},
                            liveTranscriptFrame = frame,
                            transcriptionText = frame.plainText,
                            transcriptionIsRefining = true,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(frame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-live-dark.png")
        }

    @Test
    fun `renders progressive streaming enhancing and settled stages cleanly`() =
        runSkikoComposeUiTest(size = Size(390f, 240f)) {
            val streamingFrame = stageStreamingFrame(baseMs = 1_000L)
            val enhancingFrame = enhancingLiveFrame(baseMs = 1_000L)
            val settledFrame = stageSettledFrame(baseMs = 1_000L)
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp)) {
                        LiveTranscriptCanvas(
                            text = streamingFrame.plainText,
                            liveFrame = streamingFrame,
                            isRefining = false,
                            audioLevels = listOf(0.4f, 0.8f),
                            isRecording = true,
                            reduceMotionOverride = false,
                            clockMsOverride = 1_080L,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(streamingFrame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-stage-1-streaming.png")

            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp)) {
                        LiveTranscriptCanvas(
                            text = enhancingFrame.plainText,
                            liveFrame = enhancingFrame,
                            isRefining = true,
                            audioLevels = listOf(0.4f, 0.8f),
                            isRecording = true,
                            reduceMotionOverride = false,
                            clockMsOverride = 1_450L,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(enhancingFrame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-stage-2-enhancing.png")
            maybeSaveScreenshot("mobile-glyph-morph.png")

            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp)) {
                        LiveTranscriptCanvas(
                            text = settledFrame.plainText,
                            liveFrame = settledFrame,
                            isRefining = false,
                            audioLevels = listOf(0.4f, 0.8f),
                            isRecording = true,
                            reduceMotionOverride = false,
                            clockMsOverride = 1_160L,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(settledFrame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-stage-3-settled.png")
        }

    @Test
    fun `renders rtl arabic and 200 percent font scale under reduced motion`() =
        runSkikoComposeUiTest(size = Size(390f, 420f)) {
            val rtlText = "مرحبا بالعالم من لاس فيغاس اليوم."
            val frame =
                LiveTranscriptFrame(
                    clauses =
                        listOf(
                            LiveTranscriptClause(
                                clauseId = 1L,
                                phase = TranscriptTokenPhase.REFINING,
                                phaseChangedEpochMs = 100L,
                                tokens =
                                    rtlText.split(" ").mapIndexed { idx, word ->
                                        LiveTranscriptToken(
                                            id = "rtl-$idx",
                                            text = word,
                                            phase = TranscriptTokenPhase.REFINING,
                                            firstSeenEpochMs = 100L,
                                        )
                                    },
                            ),
                        ),
                    revision = 1L,
                )
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2.0f)) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp)) {
                            LiveTranscriptCanvas(
                                text = rtlText,
                                liveFrame = frame,
                                isRefining = true,
                                audioLevels = listOf(0.6f),
                                isRecording = true,
                                reduceMotionOverride = true,
                                clockMsOverride = 150L,
                            )
                        }
                    }
                }
            }
            waitForIdle()
            onNodeWithText(rtlText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-rtl-200.png")
        }

    private fun stageStreamingFrame(baseMs: Long): LiveTranscriptFrame =
        LiveTranscriptFrame(
            clauses =
                listOf(
                    LiveTranscriptClause(
                        clauseId = 1L,
                        phase = TranscriptTokenPhase.STREAMING,
                        tokens =
                            listOf(
                                LiveTranscriptToken("s1-0", "we", TranscriptTokenPhase.STREAMING, baseMs - 400L),
                                LiveTranscriptToken("s1-1", "walked", TranscriptTokenPhase.STREAMING, baseMs - 280L),
                                LiveTranscriptToken("s1-2", "through", TranscriptTokenPhase.STREAMING, baseMs - 180L),
                                LiveTranscriptToken("s1-3", "las", TranscriptTokenPhase.STREAMING, baseMs - 40L),
                                LiveTranscriptToken("s1-4", "vegas", TranscriptTokenPhase.STREAMING, baseMs + 10L),
                            ),
                    ),
                ),
            revision = 2L,
        )

    private fun enhancingLiveFrame(baseMs: Long): LiveTranscriptFrame =
        LiveTranscriptFrame(
            clauses =
                listOf(
                    LiveTranscriptClause(
                        clauseId = 1L,
                        phase = TranscriptTokenPhase.SETTLED,
                        tokens =
                            listOf(
                                LiveTranscriptToken("c1-0", "We", TranscriptTokenPhase.SETTLED, baseMs - 900L),
                                LiveTranscriptToken("c1-1", "walked", TranscriptTokenPhase.SETTLED, baseMs - 800L),
                                LiveTranscriptToken("c1-2", "through", TranscriptTokenPhase.SETTLED, baseMs - 700L),
                                LiveTranscriptToken("c1-3", "Las", TranscriptTokenPhase.SETTLED, baseMs - 600L),
                                LiveTranscriptToken("c1-4", "Vegas", TranscriptTokenPhase.SETTLED, baseMs - 550L),
                                LiveTranscriptToken("c1-5", "at", TranscriptTokenPhase.SETTLED, baseMs - 500L),
                                LiveTranscriptToken("c1-6", "dusk.", TranscriptTokenPhase.SETTLED, baseMs - 450L),
                            ),
                    ),
                    LiveTranscriptClause(
                        clauseId = 2L,
                        phase = TranscriptTokenPhase.REFINING,
                        phaseChangedEpochMs = baseMs + 100L,
                        tokens =
                            listOf(
                                LiveTranscriptToken("c2-0", "the", TranscriptTokenPhase.REFINING, baseMs - 200L),
                                LiveTranscriptToken("c2-1", "neon", TranscriptTokenPhase.REFINING, baseMs - 150L),
                                LiveTranscriptToken("c2-2", "signs", TranscriptTokenPhase.REFINING, baseMs - 120L),
                                LiveTranscriptToken("c2-3", "were", TranscriptTokenPhase.REFINING, baseMs - 90L),
                                LiveTranscriptToken("c2-4", "glowing", TranscriptTokenPhase.REFINING, baseMs - 60L),
                                LiveTranscriptToken("c2-5", "warm", TranscriptTokenPhase.REFINING, baseMs - 40L),
                            ),
                    ),
                    LiveTranscriptClause(
                        clauseId = 3L,
                        phase = TranscriptTokenPhase.STREAMING,
                        tokens =
                            listOf(
                                LiveTranscriptToken("c3-0", "Nobody", TranscriptTokenPhase.STREAMING, baseMs + 280L),
                                LiveTranscriptToken("c3-1", "wanted", TranscriptTokenPhase.STREAMING, baseMs + 370L),
                            ),
                    ),
                ),
            revision = 4L,
        )

    private fun stageSettledFrame(baseMs: Long): LiveTranscriptFrame =
        LiveTranscriptFrame(
            clauses =
                listOf(
                    LiveTranscriptClause(
                        clauseId = 1L,
                        phase = TranscriptTokenPhase.SETTLED,
                        phaseChangedEpochMs = baseMs,
                        wasRefined = true,
                        tokens =
                            listOf(
                                LiveTranscriptToken("r1-0", "We", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "we"),
                                LiveTranscriptToken("r1-1", "walked", TranscriptTokenPhase.SETTLED, baseMs - 500L),
                                LiveTranscriptToken("r1-2", "through", TranscriptTokenPhase.SETTLED, baseMs - 400L),
                                LiveTranscriptToken("r1-3", "Las", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "las"),
                                LiveTranscriptToken("r1-4", "Vegas", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "vegas"),
                                LiveTranscriptToken("r1-5", "at", TranscriptTokenPhase.SETTLED, baseMs - 300L),
                                LiveTranscriptToken("r1-6", "dusk.", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "dusk"),
                            ),
                    ),
                ),
            revision = 5L,
        )

    private fun androidx.compose.ui.test.ComposeUiTest.maybeSaveScreenshot(filename: String) {
        val dir = System.getenv("LOGDATE_RENDER_OUT_DIR")?.takeIf { it.isNotBlank() } ?: return
        val output = File(dir).apply { mkdirs() }.resolve(filename)
        val bytes = Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes
        output.writeBytes(bytes)
    }
}
