@file:OptIn(ExperimentalMaterial3Api::class)

package app.logdate.feature.postcards.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.common.sliderValue
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_color_brightness
import logdate.client.feature.postcards.generated.resources.postcards_color_hue
import logdate.client.feature.postcards.generated.resources.postcards_color_strength
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** A color as three numbers a person can slide between. */
internal data class HsvColor(
    /** Around the color wheel, from 0 to 360. */
    val hue: Float,
    val strength: Float,
    val brightness: Float,
) {
    fun toColor(): Color = Color.hsv(hue.coerceIn(0f, FULL_TURN), strength.coerceIn(0f, 1f), brightness.coerceIn(0f, 1f))

    companion object {
        fun of(color: Color): HsvColor {
            val max = maxOf(color.red, color.green, color.blue)
            val spread = max - minOf(color.red, color.green, color.blue)
            val sixth =
                when {
                    spread == 0f -> 0f
                    max == color.red -> ((color.green - color.blue) / spread + 6f) % 6f
                    max == color.green -> (color.blue - color.red) / spread + 2f
                    else -> (color.red - color.green) / spread + 4f
                }
            return HsvColor(sixth * 60f, if (max == 0f) 0f else spread / max, max)
        }
    }
}

/** The `#RRGGBB` a canvas stores for [color]. */
internal fun hexOf(color: Color): String =
    "#" +
        (color.toArgb() and 0xFFFFFF)
            .toString(radix = 16)
            .padStart(6, '0')
            .uppercase()

/**
 * Mixes any color.
 *
 * @param color the color to start from
 * @param onColor called while a slider moves
 * @param onLetGo called when it stops
 */
@Composable
internal fun ColorSliders(
    color: String,
    onColor: (String) -> Unit,
    onLetGo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Black and gray have no hue of their own, so the sliders keep what was chosen instead of reading it back.
    var mix by remember { mutableStateOf(HsvColor.of(parseColor(color))) }
    if (hexOf(mix.toColor()) != color.uppercase()) mix = HsvColor.of(parseColor(color))

    fun choose(next: HsvColor) {
        mix = next
        onColor(hexOf(next.toColor()))
    }
    Column(modifier) {
        ColorSlider(
            name = stringResource(Res.string.postcards_color_hue),
            value = mix.hue / FULL_TURN,
            colors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
            onValue = { choose(mix.copy(hue = it * FULL_TURN)) },
            onLetGo = onLetGo,
        )
        ColorSlider(
            name = stringResource(Res.string.postcards_color_strength),
            value = mix.strength,
            colors = listOf(mix.copy(strength = 0f).toColor(), mix.copy(strength = 1f).toColor()),
            onValue = { choose(mix.copy(strength = it)) },
            onLetGo = onLetGo,
        )
        ColorSlider(
            name = stringResource(Res.string.postcards_color_brightness),
            value = mix.brightness,
            colors = listOf(mix.copy(brightness = 0f).toColor(), mix.copy(brightness = 1f).toColor()),
            onValue = { choose(mix.copy(brightness = it)) },
            onLetGo = onLetGo,
        )
    }
}

@Composable
private fun ColorSlider(
    name: String,
    value: Float,
    colors: List<Color>,
    onValue: (Float) -> Unit,
    onLetGo: () -> Unit,
) {
    Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
        state = rememberControlledSliderState(value),
        onValueChange = onValue,
        onValueChangeFinished = onLetGo,
        modifier = Modifier.sliderValue(name, "${(value * 100).roundToInt()}%"),
        track = { Box(Modifier.fillMaxWidth().height(16.dp).background(Brush.horizontalGradient(colors), CircleShape)) },
    )
}

private const val FULL_TURN = 360f
