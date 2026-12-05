@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Material 3's one-, two- and three-line list item, which every list row in LogDate uses.
 *
 * Material 3 1.5 deprecates this overload in favor of the expressive `ListItem(content = ...)`,
 * which lays a row out differently: other content padding (12dp on precision-pointer devices), a
 * different gap beside leading and trailing content, another top-alignment breakpoint, state-driven
 * shapes, and no merged semantics node for the row. Switching changes every list in the app and its
 * accessibility tree, so it waits for a deliberate migration that re-baselines the Android, Wear and
 * Desktop screenshots. Until then the deprecation is suppressed here and nowhere else; that
 * migration replaces this function's body (or its call sites) with the expressive overload.
 */
@Suppress("DEPRECATION")
@Composable
fun ClassicListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: @Composable (() -> Unit)? = null,
    supportingContent: @Composable (() -> Unit)? = null,
    leadingContent: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(),
) {
    ListItem(
        headlineContent = headlineContent,
        modifier = modifier,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        colors = colors,
    )
}
