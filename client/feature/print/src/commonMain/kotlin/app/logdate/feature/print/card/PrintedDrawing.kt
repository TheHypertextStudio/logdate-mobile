package app.logdate.feature.print.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.logdate.feature.print.product.PrintArea
import app.logdate.ui.theme.PrintedColors
import kotlin.math.roundToInt

/**
 * Sets words the same way on the screen and in a print file, at sizes that are real on paper.
 *
 * @param textStyle the app's text style. Its size and color are replaced with printed ones.
 */
class PrintedWords(
    private val textMeasurer: TextMeasurer,
    private val textStyle: TextStyle,
) {
    /** Lays out [text] across the width of [area], where [scale] is how many pixels an inch takes. */
    fun measure(
        text: String,
        fontSize: TextUnit,
        color: Color,
        area: PrintArea,
        scale: Float,
        maxLines: Int = Int.MAX_VALUE,
        align: TextAlign = TextAlign.Start,
        font: FontFamily? = null,
        weight: FontWeight? = null,
    ): TextLayoutResult {
        val width = (area.width * scale).roundToInt().coerceAtLeast(1)
        return textMeasurer.measure(
            text = text,
            style =
                textStyle.copy(
                    color = color,
                    fontSize = fontSize,
                    lineHeight = fontSize * LINE_SPACING,
                    letterSpacing = 0.sp,
                    textAlign = align,
                    // It reads the way it is written, whichever way the app runs.
                    textDirection = TextDirection.Content,
                    fontFamily = font ?: textStyle.fontFamily,
                    fontWeight = weight ?: textStyle.fontWeight,
                ),
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(minWidth = width, maxWidth = width),
            // One point is 1/72 of an inch, and the reader's text size setting doesn't change what is printed.
            density = Density(density = scale / POINTS_PER_INCH, fontScale = 1f),
        )
    }

    private companion object {
        const val LINE_SPACING = 1.35f
        const val POINTS_PER_INCH = 72f
    }
}

/**
 * Remembers what sets words in [textStyle].
 *
 * @param isForFile whether it is for print files. Those are drawn away from the main thread, where a
 *   text measurer that caches can't be shared, so it gets one without a cache.
 */
@Composable
internal fun rememberPrintedWords(
    textStyle: TextStyle,
    isForFile: Boolean = false,
): PrintedWords {
    val measurer = rememberTextMeasurer(cacheSize = if (isForFile) 0 else WORDS_KEPT)
    return remember(measurer, textStyle) { PrintedWords(measurer, textStyle) }
}

/** Draws [photo] where it shows through [frame], or a gray area until it has loaded. */
internal fun DrawScope.drawPhoto(
    photo: Painter?,
    frame: Rect,
    pictureArea: (aspectRatio: Float) -> Rect,
) {
    if (photo == null) {
        drawRect(PrintedColors.faintInk, frame.topLeft, frame.size)
        return
    }
    val picture = pictureArea(photo.aspectRatio)
    clipRect(frame.left, frame.top, frame.right, frame.bottom) {
        translate(picture.left, picture.top) {
            with(photo) { draw(picture.size) }
        }
    }
}

/** Darkens a page from [top] to its lower edge, so a caption can be read over any picture. */
internal fun DrawScope.drawCaptionShade(
    top: Float,
    page: Size,
) = drawRect(
    brush = Brush.verticalGradient(listOf(Color.Transparent, PrintedColors.shade), top, page.height),
    topLeft = Offset(0f, top),
    size = Size(page.width, page.height - top),
)

/** Width divided by height, or square for a picture that doesn't say. */
internal val Painter.aspectRatio: Float
    get() = intrinsicSize.let { if (it.width > 0f && it.height > 0f) it.width / it.height else 1f }

internal fun PrintArea.rect(scale: Float): Rect = Rect(left * scale, top * scale, right * scale, bottom * scale)

internal fun PrintArea.size(scale: Float): Size = Size(width * scale, height * scale)

/** The scale text sizes are chosen at, so the screen and the print file always agree on them. */
internal const val FIT_CHECK_SCALE = 300f
private const val WORDS_KEPT = 16
