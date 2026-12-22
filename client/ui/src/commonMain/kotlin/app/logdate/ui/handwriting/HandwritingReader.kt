package app.logdate.ui.handwriting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import app.logdate.shared.model.HandwritingDocument
import app.logdate.shared.model.HandwritingStroke
import app.logdate.ui.platform.rememberScreenReaderActive
import kotlinx.coroutines.delay
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.handwriting_words
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

/** Turns handwriting into words on this device. The ink never leaves it. */
interface HandwritingReader {
    /** The words in [document], one written line per line, or null when they can't be read here or yet. */
    suspend fun read(document: HandwritingDocument): String?
}

/** Reads handwriting aloud where the app can. Null on devices without a reader. */
val LocalHandwritingReader = staticCompositionLocalOf<HandwritingReader?> { null }

/**
 * What a screen reader says for handwriting: its words when they can be read, and [fallback] until then.
 *
 * Nothing is recognized unless a screen reader is on, so nobody else pays for the work or for the
 * language download it needs the first time.
 *
 * @param key Changes when the ink changes.
 * @param document The ink, only asked for when it is about to be read.
 */
@Composable
fun handwritingDescription(
    key: Any,
    fallback: String,
    document: () -> HandwritingDocument,
): String {
    val reader = LocalHandwritingReader.current
    val screenReaderOn by rememberScreenReaderActive()
    val ink by rememberUpdatedState(document)
    val words by produceState<String?>(initialValue = null, key, reader, screenReaderOn) {
        if (reader == null || !screenReaderOn) {
            value = null
            return@produceState
        }
        // Someone may still be writing. Wait for a pause before reading the page again.
        delay(WRITING_PAUSE)
        value = reader.read(ink())?.trim()?.ifEmpty { null }
    }
    return words?.let { stringResource(Res.string.handwriting_words, it) } ?: fallback
}

/** Where a stroke sits on the page after it was moved, turned or resized. */
data class PlacedStroke(
    val points: List<Pair<Float, Float>>,
) {
    val top: Float = points.minOf { it.second }
    val bottom: Float = points.maxOf { it.second }
    val height: Float get() = bottom - top
    val middle: Float get() = (top + bottom) / 2f
}

/**
 * The pen strokes of this page grouped into written lines, top to bottom, each in the order it was
 * written. Recognizers read one line at a time. Highlighter and eraser marks aren't words.
 */
fun HandwritingDocument.writtenLines(): List<List<PlacedStroke>> {
    val strokes = strokes.filter { it.tool == "pen" && it.points.isNotEmpty() }.map { it.placed() }
    if (strokes.isEmpty()) return emptyList()
    val typicalHeight = strokes.map { it.height }.sorted()[strokes.size / 2]
    // Dots, commas and crossbars are too small to start a line, so letters settle the lines first.
    val (letters, marks) = strokes.partition { it.height >= typicalHeight * SMALL_MARK_SHARE }
    val lines = mutableListOf<MutableList<PlacedStroke>>()
    letters.sortedBy { it.middle }.forEach { stroke ->
        val line = lines.lastOrNull()
        val lineMiddle = line?.map { it.middle }?.average()?.toFloat()
        if (line != null && lineMiddle != null && stroke.middle - lineMiddle <= maxOf(typicalHeight, stroke.height) * SAME_LINE_SHARE) {
            line += stroke
        } else {
            lines += mutableListOf(stroke)
        }
    }
    marks.forEach { mark ->
        lines.minBy { line -> line.minOf { abs(it.middle - mark.middle) } } += mark
    }
    val writtenOrder = strokes.withIndex().associate { (index, stroke) -> stroke to index }
    return lines.map { line -> line.sortedBy { writtenOrder[it] } }
}

private fun HandwritingStroke.placed(): PlacedStroke {
    val radians = rotation * DEGREES_TO_RADIANS
    return PlacedStroke(
        points.map { point ->
            val scaledX = point.x * scaleX
            val scaledY = point.y * scaleY
            (x + scaledX * cos(radians) - scaledY * sin(radians)) to (y + scaledX * sin(radians) + scaledY * cos(radians))
        },
    )
}

private val WRITING_PAUSE = 700.milliseconds
private const val SMALL_MARK_SHARE = 0.4f
private const val SAME_LINE_SHARE = 0.75f
private const val DEGREES_TO_RADIANS = 0.017453292f
