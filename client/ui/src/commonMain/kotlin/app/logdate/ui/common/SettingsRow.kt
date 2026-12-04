@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.ui.platform.rememberSystemReduceMotion

/**
 * Shared layout and typography for settings rows. Prefer the navigation, toggle or simple
 * wrappers for ordinary preferences; use these slots for independently actionable controls.
 * Titles use bodyLarge, descriptions bodyMedium and overlines labelSmall on every settings page.
 * Interaction belongs to the wrapper so a passive status never acquires a fake click target.
 *
 * @param selected whether the row is the open item of a list that shows its destination beside it.
 *   A selected row fills with the `secondaryContainer` role and its corners spring round, so the
 *   open destination stands apart from its group; deselecting springs it back. With reduced motion
 *   the change is immediate.
 */
@Composable
fun SettingsRow(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = LocalSettingsEnabled.current,
    selected: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    // A selected row grows from the square corners it has inside its group to the theme's
    // extra-large corners.
    val selectedShape = MaterialTheme.shapes.extraLarge
    val motion = MaterialTheme.motionScheme
    val reduceMotion by rememberSystemReduceMotion()
    val selection by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else motion.fastSpatialSpec(),
        label = "settingsRowSelection",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else ListItemDefaults.containerColor,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "settingsRowContainer",
    )
    val colors =
        if (selected) {
            ListItemDefaults.colors(
                containerColor = containerColor,
                headlineColor = scheme.onSecondaryContainer,
                overlineColor = scheme.onSecondaryContainer,
                supportingColor = scheme.onSecondaryContainer,
                leadingIconColor = scheme.onSecondaryContainer,
                trailingIconColor = scheme.onSecondaryContainer,
            )
        } else {
            ListItemDefaults.colors(containerColor = containerColor)
        }
    ListItem(
        colors = colors,
        headlineContent = { ProvideTextStyle(MaterialTheme.typography.bodyLarge, headlineContent) },
        supportingContent = supportingContent?.let { { ProvideTextStyle(MaterialTheme.typography.bodyMedium, it) } },
        overlineContent = overlineContent?.let { { ProvideTextStyle(MaterialTheme.typography.labelSmall, it) } },
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        // The clip comes first so the wrapper's ripple follows the selected row's rounded corners.
        modifier =
            Modifier
                .then(
                    if (selection > 0f) {
                        Modifier.clip(selectedShape.scaledBy(selection.coerceIn(0f, 1.2f)))
                    } else {
                        Modifier
                    },
                ).then(modifier)
                .fillMaxWidth()
                .disabledAlpha(enabled),
    )
}

/** This shape with every corner scaled by [fraction], from square at 0 to this shape at 1. */
private fun CornerBasedShape.scaledBy(fraction: Float): Shape =
    object : Shape {
        override fun createOutline(
            size: Size,
            layoutDirection: LayoutDirection,
            density: Density,
        ): Outline {
            fun CornerSize.scaled() = CornerSize(toPx(size, density) * fraction)
            return copy(topStart.scaled(), topEnd.scaled(), bottomEnd.scaled(), bottomStart.scaled())
                .createOutline(size, layoutDirection, density)
        }
    }
