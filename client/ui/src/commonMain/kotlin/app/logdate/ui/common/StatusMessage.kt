@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.step.StepMark
import app.logdate.ui.step.StepMarkSurface
import app.logdate.ui.theme.Spacing

private val StatusMarkSize = 72.dp
private val StatusIconSize = 36.dp
private val StatusMaxWidth = 400.dp

/**
 * A centered message for a place that has nothing to show yet or could not load: an expressive
 * [mark] holding [icon], a [title], an optional [body], and an optional [action] such as a retry
 * button.
 *
 * Each place picks its own mark, the same way each step of a flow does, so an empty journal and a
 * missing note are told apart by shape and color as well as by words.
 */
@Composable
fun StatusMessage(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    body: String? = null,
    mark: StepMark = StepMark.Default,
    action: (@Composable () -> Unit)? = null,
) {
    StatusMessage(
        title = title,
        modifier = modifier,
        body = body,
        mark = mark,
        action = action,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(StatusIconSize)) },
    )
}

/** [StatusMessage] with any icon content, such as a platform painter. */
@Composable
fun StatusMessage(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    mark: StepMark = StepMark.Default,
    action: (@Composable () -> Unit)? = null,
    icon: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.widthIn(max = StatusMaxWidth).padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
    ) {
        StepMarkSurface(mark = mark, size = StatusMarkSize) { icon() }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Presence(value = body) { shown ->
            Text(
                text = shown,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        @StaticBranch(StaticBranchReason.OptionalSlot)
        if (action != null) {
            Spacer(Modifier.height(Spacing.md))
            action()
        }
    }
}
