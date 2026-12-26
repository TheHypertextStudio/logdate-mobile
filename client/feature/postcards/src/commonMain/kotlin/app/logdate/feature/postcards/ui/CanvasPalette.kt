package app.logdate.feature.postcards.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.caveat_regular
import logdate.client.feature.postcards.generated.resources.dancing_script_regular
import logdate.client.feature.postcards.generated.resources.patrick_hand_regular
import logdate.client.feature.postcards.generated.resources.postcards_color_number
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Colors offered for a canvas. They are saved with it, so they stay the same in light and dark. */
object CanvasPalette {
    val paper = listOf("#F3ECDF", "#FFFFFF", "#E4E9F2", "#E3EBDD", "#F4DDD3", "#D9CFE3", "#33404F", "#1E1D1B")
    const val DARK_INK = "#2E2B28"
    const val LIGHT_INK = "#FFFFFF"
    val ink = listOf(DARK_INK, LIGHT_INK, "#B3452F", "#D08A2E", "#4C7A53", "#33638C", "#75508F")
}

/** Fonts offered for words. */
enum class FontChoice(
    val id: String,
    val displayName: String,
) {
    CAVEAT("caveat", "Caveat"),
    DANCING_SCRIPT("dancing-script", "Dancing Script"),
    PATRICK_HAND("patrick-hand", "Patrick Hand"),
}

@Composable
internal fun FontChoice.fontFamily(): FontFamily =
    FontFamily(
        Font(
            when (this) {
                FontChoice.CAVEAT -> Res.font.caveat_regular
                FontChoice.DANCING_SCRIPT -> Res.font.dancing_script_regular
                FontChoice.PATRICK_HAND -> Res.font.patrick_hand_regular
            },
        ),
    )

/** A row of color swatches with one chosen. [names] tells a screen reader which row a color is in. */
@Composable
internal fun ColorChoices(
    colors: List<String>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    names: StringResource = Res.string.postcards_color_number,
) {
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        colors.forEachIndexed { index, color ->
            val isSelected = color.equals(selected, ignoreCase = true)
            val name = stringResource(names, index + 1)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.large)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(color) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                val motion = MaterialTheme.motionScheme
                val palette = MaterialTheme.colorScheme
                val ring by animateColorAsState(if (isSelected) palette.primary else palette.outlineVariant, motion.fastEffectsSpec())
                val ringWidth by animateDpAsState(if (isSelected) 3.dp else 1.dp, motion.fastEffectsSpec())
                val gap by animateDpAsState(if (isSelected) 5.dp else 0.dp, motion.fastEffectsSpec())
                Surface(
                    color = parseColor(color),
                    shape = CircleShape,
                    modifier =
                        Modifier
                            .size(36.dp)
                            .border(ringWidth, ring, CircleShape)
                            .padding(gap),
                ) {}
            }
        }
    }
}
