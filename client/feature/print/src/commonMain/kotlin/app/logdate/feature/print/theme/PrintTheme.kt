@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Colors the screens around a printed thing after the thing itself, so a sunset is ordered in the
 * colors of the sunset. Until [picture] has loaded, the app's own colors stay.
 *
 * @param picture has to be readable off screen, see `loadCardPhoto(isForFile = true)`
 */
@Composable
fun PrintTheme(
    picture: Painter?,
    content: @Composable () -> Unit,
) {
    val base = MaterialTheme.colorScheme
    val seed by produceState<Color?>(null, picture) { value = picture?.let { withContext(Dispatchers.Default) { it.mainColor() } } }
    val isDark = base.surface.luminance() < HALF
    val scheme = remember(seed, base, isDark) { seed?.let { base.around(it, isDark) } ?: base }
    MaterialTheme(colorScheme = scheme.animated()) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
    }
}

/** The color that stands for this picture, or null when it can't be read or has no color to speak of. */
internal fun Painter.mainColor(): Color? =
    try {
        val sample = ImageBitmap(SAMPLE_PX, SAMPLE_PX)
        val size = Size(SAMPLE_PX.toFloat(), SAMPLE_PX.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(sample), size) { with(this@mainColor) { draw(size) } }
        val pixels = IntArray(SAMPLE_PX * SAMPLE_PX).also { sample.readPixels(it) }
        val counts = QuantizerCelebi.quantize(pixels, MAX_COLORS)
        Score.score(counts, 1, null, true).firstOrNull()?.let { Color(it) }
    } catch (e: IllegalArgumentException) {
        // Android throws this for a picture kept in graphics memory, which can't be drawn off screen.
        Napier.e("Could not read the colors of a picture", e)
        null
    }

/** Keeps the roles that don't depend on a seed, such as errors, as the app has them. */
private fun ColorScheme.around(
    seed: Color,
    isDark: Boolean,
): ColorScheme {
    val from = SchemeTonalSpot(Hct.fromInt(seed.toArgb()), isDark, 0.0)
    return copy(
        primary = Color(from.primary),
        onPrimary = Color(from.onPrimary),
        primaryContainer = Color(from.primaryContainer),
        onPrimaryContainer = Color(from.onPrimaryContainer),
        inversePrimary = Color(from.inversePrimary),
        secondary = Color(from.secondary),
        onSecondary = Color(from.onSecondary),
        secondaryContainer = Color(from.secondaryContainer),
        onSecondaryContainer = Color(from.onSecondaryContainer),
        tertiary = Color(from.tertiary),
        onTertiary = Color(from.onTertiary),
        tertiaryContainer = Color(from.tertiaryContainer),
        onTertiaryContainer = Color(from.onTertiaryContainer),
        background = Color(from.background),
        onBackground = Color(from.onBackground),
        surface = Color(from.surface),
        onSurface = Color(from.onSurface),
        surfaceVariant = Color(from.surfaceVariant),
        onSurfaceVariant = Color(from.onSurfaceVariant),
        surfaceTint = Color(from.surfaceTint),
        outline = Color(from.outline),
        outlineVariant = Color(from.outlineVariant),
        surfaceBright = Color(from.surfaceBright),
        surfaceDim = Color(from.surfaceDim),
        surfaceContainer = Color(from.surfaceContainer),
        surfaceContainerHigh = Color(from.surfaceContainerHigh),
        surfaceContainerHighest = Color(from.surfaceContainerHighest),
        surfaceContainerLow = Color(from.surfaceContainerLow),
        surfaceContainerLowest = Color(from.surfaceContainerLowest),
    )
}

/** The roles these screens use, moving to a new picture's colors instead of jumping to them. */
@Composable
private fun ColorScheme.animated(): ColorScheme =
    copy(
        primary = primary.animated(),
        onPrimary = onPrimary.animated(),
        primaryContainer = primaryContainer.animated(),
        onPrimaryContainer = onPrimaryContainer.animated(),
        secondaryContainer = secondaryContainer.animated(),
        onSecondaryContainer = onSecondaryContainer.animated(),
        surface = surface.animated(),
        surfaceContainerLow = surfaceContainerLow.animated(),
        surfaceContainer = surfaceContainer.animated(),
        surfaceContainerHigh = surfaceContainerHigh.animated(),
        surfaceContainerHighest = surfaceContainerHighest.animated(),
    )

@Composable
private fun Color.animated(): Color {
    val color by animateColorAsState(this, MaterialTheme.motionScheme.slowEffectsSpec(), label = "Print color")
    return color
}

/** Enough pixels to tell a picture's colors, few enough to count while someone is looking. */
private const val SAMPLE_PX = 96
private const val MAX_COLORS = 64
private const val HALF = 0.5f
