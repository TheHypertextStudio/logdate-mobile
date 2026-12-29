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
    fun `renders streaming frontier and diff morph highlight states cleanly`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val frame = sampleLiveFrame(baseMs = 1_000L)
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
    fun `renders dark mode with settled refinement and active speaking tail`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val frame = sampleLiveFrame(baseMs = 1_000L)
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
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(frame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-live-dark.png")
        }

    @Test
    fun `renders mid-animation stagger and revision wash without layout shift`() =
        runSkikoComposeUiTest(size = Size(390f, 280f)) {
            val frame = sampleLiveFrame(baseMs = 1_000L)
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(20.dp)) {
                        LiveTranscriptCanvas(
                            text = frame.plainText,
                            liveFrame = frame,
                            isRefining = false,
                            audioLevels = listOf(0.4f, 0.8f),
                            isRecording = true,
                            reduceMotionOverride = false,
                            clockMsOverride = 1_120L,
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText(frame.plainText).assertIsDisplayed()
            maybeSaveScreenshot("mobile-glyph-morph.png")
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
                                phase = TranscriptTokenPhase.SETTLED,
                                tokens =
                                    rtlText.split(" ").mapIndexed { idx, word ->
                                        LiveTranscriptToken(
                                            id = "rtl-$idx",
                                            text = word,
                                            phase = TranscriptTokenPhase.SETTLED,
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
                                isRefining = false,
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

    private fun sampleLiveFrame(baseMs: Long): LiveTranscriptFrame {
        val settledTokens =
            listOf(
                LiveTranscriptToken("c1-0", "We", TranscriptTokenPhase.SETTLED, baseMs - 900L),
                LiveTranscriptToken("c1-1", "walked", TranscriptTokenPhase.SETTLED, baseMs - 800L),
                LiveTranscriptToken("c1-2", "through", TranscriptTokenPhase.SETTLED, baseMs - 700L),
                LiveTranscriptToken("c1-3", "Las", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "las"),
                LiveTranscriptToken("c1-4", "Vegas", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "vegas"),
                LiveTranscriptToken("c1-5", "at", TranscriptTokenPhase.SETTLED, baseMs - 500L),
                LiveTranscriptToken("c1-6", "dusk.", TranscriptTokenPhase.SETTLED, baseMs, revisedFromText = "dusk"),
            )
        val streamingTokens =
            listOf(
                LiveTranscriptToken("c2-0", "The", TranscriptTokenPhase.STREAMING, baseMs - 100L),
                LiveTranscriptToken("c2-1", "neon", TranscriptTokenPhase.STREAMING, baseMs - 40L),
                LiveTranscriptToken("c2-2", "was", TranscriptTokenPhase.STREAMING, baseMs),
                LiveTranscriptToken("c2-3", "glowing", TranscriptTokenPhase.STREAMING, baseMs + 20L),
            )
        return LiveTranscriptFrame(
            clauses =
                listOf(
                    LiveTranscriptClause(clauseId = 1L, tokens = settledTokens, phase = TranscriptTokenPhase.SETTLED),
                    LiveTranscriptClause(clauseId = 2L, tokens = streamingTokens, phase = TranscriptTokenPhase.STREAMING),
                ),
            revision = 4L,
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.maybeSaveScreenshot(filename: String) {
        val dir = System.getenv("LOGDATE_RENDER_OUT_DIR")?.takeIf { it.isNotBlank() } ?: return
        val output = File(dir).apply { mkdirs() }.resolve(filename)
        val bytes = Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes
        output.writeBytes(bytes)
    }
}
