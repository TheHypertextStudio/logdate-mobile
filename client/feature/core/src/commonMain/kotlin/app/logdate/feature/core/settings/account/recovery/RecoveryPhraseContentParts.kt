@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.recovery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import app.logdate.ui.common.SettingsAction
import app.logdate.ui.common.SettingsActionStatus
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.rememberActionFeedback
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.recovery_phrase_auth_unavailable
import logdate.client.feature.core.generated.resources.recovery_phrase_confirming
import logdate.client.feature.core.generated.resources.recovery_phrase_copied
import logdate.client.feature.core.generated.resources.recovery_phrase_copy
import logdate.client.feature.core.generated.resources.recovery_phrase_copy_failed
import logdate.client.feature.core.generated.resources.recovery_phrase_copying
import logdate.client.feature.core.generated.resources.recovery_phrase_show
import logdate.client.feature.core.generated.resources.recovery_phrase_unreadable
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RevealAction(
    state: PhraseRevealState,
    onReveal: () -> Unit,
) {
    val busy = state == PhraseRevealState.Authenticating || state == PhraseRevealState.Reading
    SettingsAction(
        label = stringResource(Res.string.recovery_phrase_show),
        busyLabel = stringResource(Res.string.recovery_phrase_confirming),
        status =
            when {
                busy -> SettingsActionStatus.BUSY
                state is PhraseRevealState.Failed -> SettingsActionStatus.FAILED
                else -> SettingsActionStatus.IDLE
            },
        error =
            (state as? PhraseRevealState.Failed)?.let {
                stringResource(
                    if (it.reason == RevealFailure.UNREADABLE) {
                        Res.string.recovery_phrase_unreadable
                    } else {
                        Res.string.recovery_phrase_auth_unavailable
                    },
                )
            },
        icon = Icons.Rounded.Visibility,
        onClick = onReveal,
    )
}

@Composable
internal fun CopyPhraseAction(
    words: List<String>,
    onCopy: (suspend (List<String>) -> Unit)?,
) {
    val clipboard = LocalClipboard.current
    val feedback = rememberActionFeedback(key = words)
    SettingsAction(
        label = stringResource(Res.string.recovery_phrase_copy),
        busyLabel = stringResource(Res.string.recovery_phrase_copying),
        successLabel = stringResource(Res.string.recovery_phrase_copied),
        error = stringResource(Res.string.recovery_phrase_copy_failed),
        status = feedback.status,
        icon = Icons.Rounded.ContentCopy,
        onClick = {
            feedback.run {
                if (onCopy != null) {
                    onCopy(words)
                } else {
                    clipboard.setClipEntry(plainTextClipEntry(words.joinToString(" "), sensitive = true))
                }
            }
        },
    )
}

/** Removed directly on Hide. Only the incoming words animate; no outgoing secret is retained. */
@Composable
internal fun PhraseGrid(
    words: List<String>,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    var entered by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (entered || reduceMotion) 1f else 0f, tween(if (reduceMotion) 0 else 160), label = "Reveal phrase")
    LaunchedEffect(Unit) { entered = true }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val wordStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
    val numberStyle = MaterialTheme.typography.labelMedium
    val numberWidth =
        with(density) {
            (1..words.size).maxOf { textMeasurer.measure(it.toString(), numberStyle, maxLines = 1).size.width }.toDp()
        }.coerceAtLeast(SettingsDefaults.IconSize)
    val wordWidth = with(density) { words.maxOf { textMeasurer.measure(it, wordStyle, maxLines = 1).size.width }.toDp() }
    BoxWithConstraints(modifier.graphicsLayer { this.alpha = alpha }) {
        val columnWidth = numberWidth + Spacing.sm + wordWidth
        val columns = if (maxWidth >= columnWidth * 2 + Spacing.lg) 2 else 1
        val rows = (words.size + columns - 1) / columns
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            words.chunked(rows.coerceAtLeast(1)).forEachIndexed { column, columnWords ->
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    columnWords.forEachIndexed { row, word ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = (column * rows + row + 1).toString(),
                                style = numberStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(numberWidth),
                            )
                            Text(word, style = wordStyle, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = Spacing.sm))
                        }
                    }
                }
            }
        }
    }
}
