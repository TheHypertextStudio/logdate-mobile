@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

/**
 * Shared layout and typography for settings rows. Prefer the navigation, toggle or simple
 * wrappers for ordinary preferences; use these slots for independently actionable controls.
 * Titles use bodyLarge, descriptions bodyMedium and overlines labelSmall on every settings page.
 * Interaction belongs to the wrapper so a passive status never acquires a fake click target.
 *
 * @param selected whether the row is the open item of a list that shows its destination beside it;
 *   a selected row uses the `secondaryContainer` and `onSecondaryContainer` roles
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
    ListItem(
        colors =
            if (selected) {
                ListItemDefaults.colors(
                    containerColor = scheme.secondaryContainer,
                    headlineColor = scheme.onSecondaryContainer,
                    overlineColor = scheme.onSecondaryContainer,
                    supportingColor = scheme.onSecondaryContainer,
                    leadingIconColor = scheme.onSecondaryContainer,
                    trailingIconColor = scheme.onSecondaryContainer,
                )
            } else {
                ListItemDefaults.colors()
            },
        headlineContent = { ProvideTextStyle(MaterialTheme.typography.bodyLarge, headlineContent) },
        supportingContent = supportingContent?.let { { ProvideTextStyle(MaterialTheme.typography.bodyMedium, it) } },
        overlineContent = overlineContent?.let { { ProvideTextStyle(MaterialTheme.typography.labelSmall, it) } },
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        modifier =
            modifier
                .then(if (selected) Modifier.clip(MaterialTheme.shapes.medium) else Modifier)
                .fillMaxWidth()
                .disabledAlpha(enabled),
    )
}
