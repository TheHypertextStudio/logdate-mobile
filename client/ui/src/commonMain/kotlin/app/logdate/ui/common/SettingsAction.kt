@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.common_try_again
import org.jetbrains.compose.resources.stringResource

/**
 * Presentation only: the caller owns work, results, and localized feedback. [rememberActionFeedback] runs the work
 * and drives this status for a button whose action has no other visible result: done shows a check and
 * [successLabel], then resets; failed offers [retryLabel].
 */
enum class SettingsActionStatus {
    IDLE,
    BUSY,
    SUCCEEDED,
    FAILED,
}

@Composable
fun SettingsAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    status: SettingsActionStatus = SettingsActionStatus.IDLE,
    busyLabel: String = label,
    successLabel: String = label,
    error: String? = null,
    icon: ImageVector? = null,
    retryLabel: String = stringResource(Res.string.common_try_again),
) {
    val reduceMotion by rememberSystemReduceMotion()
    val duration = if (reduceMotion) 0 else 160
    Column(
        modifier = modifier.animateContentSize(tween(duration)),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
    ) {
        Button(onClick = onClick, enabled = status != SettingsActionStatus.BUSY, modifier = Modifier.fillMaxWidth()) {
            val leading =
                when (status) {
                    SettingsActionStatus.BUSY -> ActionLeading.Busy
                    SettingsActionStatus.SUCCEEDED -> ActionLeading.Done
                    else -> if (icon != null) ActionLeading.Icon else ActionLeading.None
                }
            // The leading slot holds the icon, the indicator while busy, or a check once done; it leaves when none applies.
            Presence(visible = leading != ActionLeading.None, axis = PresenceAxis.Horizontal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ContentSwap(targetState = leading, label = "Settings action leading") { shown ->
                        when (shown) {
                            ActionLeading.Busy -> LoadingIndicator(modifier = Modifier.size(18.dp))
                            ActionLeading.Done -> Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            ActionLeading.Icon, ActionLeading.None ->
                                Icon(icon ?: Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(Spacing.sm))
                }
            }
            AnimatedContent(
                targetState =
                    when (status) {
                        SettingsActionStatus.BUSY -> busyLabel
                        SettingsActionStatus.SUCCEEDED -> successLabel
                        SettingsActionStatus.FAILED -> retryLabel
                        SettingsActionStatus.IDLE -> label
                    },
                transitionSpec = {
                    (fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)))
                        .using(SizeTransform { _, _ -> tween(duration) })
                },
                label = "Settings action feedback",
            ) { text ->
                Text(text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        Presence(value = error?.takeIf { status == SettingsActionStatus.FAILED }) { failure ->
            Text(
                failure,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private enum class ActionLeading { None, Icon, Busy, Done }
