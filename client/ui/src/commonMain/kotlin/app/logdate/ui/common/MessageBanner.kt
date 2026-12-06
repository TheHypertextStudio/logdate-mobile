@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_dismiss
import org.jetbrains.compose.resources.stringResource

/**
 * What a [MessageBanner] shows. Kept nullable at the call site (rather than a separate
 * `visible: Boolean`) so [MessageBanner] can play its exit with the last known
 * content instead of going blank the instant the source state disappears.
 */
data class BannerContent(
    val message: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val action: Pair<String, () -> Unit>? = null,
    val dismissible: Boolean = false,
)

/**
 * Tonal, animated banner for surfacing something that needs the user's attention. Shared shell
 * behind feature-specific banners (such as the sync banner) so they share one visual and motion
 * language instead of each hand-rolling their own.
 */
@Composable
fun MessageBanner(
    content: BannerContent?,
    modifier: Modifier = Modifier,
    outerPadding: PaddingValues = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
    onDismiss: () -> Unit = {},
) {
    // Keeps the last banner on screen while it leaves, and grows its space so nothing below jumps.
    Presence(value = content, modifier = modifier, label = "MessageBanner") { shown ->
        Surface(
            color = shown.containerColor,
            contentColor = shown.contentColor,
            // MD3 extra-large container radius (28dp). Uniform rounding reads cleaner here
            // than the asymmetric variant — the banner already has plenty of presence from
            // its tonal color and width; bending the corners adds noise without meaning.
            shape = MaterialTheme.shapes.extraLarge,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(outerPadding),
        ) {
            Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Icon(
                        imageVector = shown.icon,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = shown.message,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                // The actions leave with the banner content they were shown for.
                Presence(value = shown.takeIf { it.action != null || it.dismissible }) { shown ->
                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Presence(value = shown.action, axis = PresenceAxis.Horizontal) { (label, onAction) ->
                            TextButton(onClick = onAction) { Text(label) }
                        }
                        Presence(visible = shown.dismissible, axis = PresenceAxis.Horizontal) {
                            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_dismiss)) }
                        }
                    }
                }
            }
        }
    }
}
