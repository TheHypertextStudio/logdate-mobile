@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.layout.LocalEditorCorners
import app.logdate.ui.media.formatPlaybackTime
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.keep_recording
import logdate.client.feature.editor.generated.resources.quiet_stop_countdown
import logdate.client.feature.editor.generated.resources.quiet_stop_title
import org.jetbrains.compose.resources.stringResource

/**
 * Says that a quiet recording is about to save itself, and lets someone record on.
 *
 * Someone who recorded a quiet room on purpose needs only one tap. Someone who fell asleep, or forgot the
 * recording, needs none. The button goes under the words when large text leaves no room beside them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuietStopNotice(
    secondsLeft: Int,
    onKeepRecording: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("quiet_stop_notice"),
        shape = RoundedCornerShape(LocalEditorCorners.current.controlRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        FlowRow(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.quiet_stop_title),
                    style = MaterialTheme.typography.bodyLarge,
                    // Read out once. The countdown is not, because it changes every second.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    text = stringResource(Res.string.quiet_stop_countdown, formatPlaybackTime(secondsLeft * 1_000L)),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = onKeepRecording, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.keep_recording))
            }
        }
    }
}
