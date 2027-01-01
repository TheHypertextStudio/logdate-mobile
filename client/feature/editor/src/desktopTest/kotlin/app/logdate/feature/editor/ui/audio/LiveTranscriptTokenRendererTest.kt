package app.logdate.feature.editor.ui.audio

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import app.logdate.client.media.audio.transcription.LiveTranscriptClause
import app.logdate.client.media.audio.transcription.LiveTranscriptFrame
import app.logdate.client.media.audio.transcription.LiveTranscriptToken
import app.logdate.client.media.audio.transcription.TranscriptTokenPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LiveTranscriptTokenRendererTest {
    @Test
    fun `a long recording is drawn in a few passes however many words it holds`() {
        val paragraph = paragraph(settled = 3_000, streaming = 3, revisedAt = null)
        val layout = measure(paragraph.text)
        assertTrue(layout.lineCount > 100)

        val moving = movingTokenIndices(paragraph.tokens, nowMs = NOW)
        val passes = restingRuns(paragraph.tokens, moving, isRecording = true).flatMap { runRects(layout, it.startChar, it.endChar) }

        assertEquals(listOf(3_002), moving)
        assertTrue(passes.size <= 6, "Drew the paragraph ${passes.size} times")
    }

    @Test
    fun `every word is drawn exactly once, at rest or moving`() {
        val paragraph = paragraph(settled = 200, streaming = 8, revisedAt = 90)
        val layout = measure(paragraph.text)
        val moving = movingTokenIndices(paragraph.tokens, nowMs = NOW)
        val runs = restingRuns(paragraph.tokens, moving, isRecording = true)

        assertEquals(listOf(90, 207), moving)
        assertEquals(listOf(false, false, true), runs.map { it.isTentative })
        paragraph.tokens.forEachIndexed { index, token ->
            val holding = runs.filter { token.startChar >= it.startChar && token.endChar <= it.endChar }
            assertEquals(if (index in moving) 0 else 1, holding.size, "Word $index")
            holding.forEach { run ->
                val rects = runRects(layout, run.startChar, run.endChar)
                tokenLineRects(layout, token.startChar, token.endChar).forEach { word ->
                    assertTrue(rects.any { it.holds(word) }, "Word $index isn't inside the drawn area")
                }
            }
        }
    }

    @Test
    fun `words stop being tentative when the recording pauses`() {
        val paragraph = paragraph(settled = 4, streaming = 2, revisedAt = null)

        val runs = restingRuns(paragraph.tokens, moving = emptyList(), isRecording = false)

        assertEquals(listOf(RestingRun(0, paragraph.text.length, isTentative = false)), runs)
    }

    private fun Rect.holds(other: Rect): Boolean =
        left <= other.left + 1f && top <= other.top + 1f && right >= other.right - 1f && bottom >= other.bottom - 1f

    private fun measure(text: String): TextLayoutResult {
        lateinit var layout: TextLayoutResult
        runSkikoComposeUiTest {
            setContent {
                layout = rememberTextMeasurer().measure(text, constraints = Constraints(maxWidth = 360))
            }
            waitForIdle()
        }
        return layout
    }

    /** [settled] old words, then [streaming] words of which the newest has just been heard. */
    private fun paragraph(
        settled: Int,
        streaming: Int,
        revisedAt: Int?,
    ): TranscriptParagraphModel {
        val old =
            List(settled) { index ->
                val revised = index == revisedAt
                LiveTranscriptToken(
                    id = "old-$index",
                    text = "word$index",
                    phase = TranscriptTokenPhase.SETTLED,
                    firstSeenEpochMs = if (revised) NOW else 1L,
                    revisedFromText = if (revised) "ward" else null,
                )
            }
        val new =
            List(streaming) { index ->
                val firstSeen = if (index == streaming - 1) NOW else 1L
                LiveTranscriptToken("new-$index", "next$index", TranscriptTokenPhase.STREAMING, firstSeen)
            }
        val clauses =
            listOf(
                LiveTranscriptClause(clauseId = 1L, phase = TranscriptTokenPhase.SETTLED, tokens = old),
                LiveTranscriptClause(clauseId = 2L, phase = TranscriptTokenPhase.STREAMING, tokens = new),
            )
        return buildParagraphModels(text = "", liveFrame = LiveTranscriptFrame(clauses, revision = 1L), isRefining = false).single()
    }

    private companion object {
        const val NOW = 10_000L
    }
}
