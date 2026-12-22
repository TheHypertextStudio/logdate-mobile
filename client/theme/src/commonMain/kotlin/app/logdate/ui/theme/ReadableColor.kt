package app.logdate.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/** The contrast that text of any size needs against its background. */
const val MIN_TEXT_CONTRAST = 4.5f

/** How strongly this color stands out from [background], from 1 (the same) to 21 (black on white). */
fun Color.contrastWith(background: Color): Float {
    val ink = compositeOver(background).luminance()
    val paper = background.luminance()
    return (max(ink, paper) + 0.05f) / (min(ink, paper) + 0.05f)
}

/** Black or white, whichever contrasts more with [background]. One of them always reaches [MIN_TEXT_CONTRAST]. */
fun readableInkOn(background: Color): Color = if (background.luminance() > EQUAL_CONTRAST_LUMINANCE) Color.Black else Color.White

/**
 * This color, moved toward black or white only as far as text needs to be readable on [background].
 *
 * Use it for text drawn in a color the theme doesn't control, such as a journal's own color.
 */
fun Color.readableOn(background: Color): Color {
    val solid = compositeOver(background)
    val ink = readableInkOn(background)
    return (0..TINT_STEPS)
        .asSequence()
        .map { step -> lerp(solid, ink, step / TINT_STEPS.toFloat()) }
        .firstOrNull { it.contrastWith(background) >= MIN_TEXT_CONTRAST }
        ?: ink
}

/** The luminance at which black and white text contrast equally. */
private const val EQUAL_CONTRAST_LUMINANCE = 0.179f
private const val TINT_STEPS = 20
