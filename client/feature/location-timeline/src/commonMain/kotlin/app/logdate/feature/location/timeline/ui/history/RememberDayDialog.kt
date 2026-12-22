@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.logdate.client.text.UiText
import app.logdate.client.text.asString
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import logdate.client.feature.location.timeline.generated.resources.Res
import logdate.client.feature.location.timeline.generated.resources.history_app_permission_settings
import logdate.client.feature.location.timeline.generated.resources.history_cancel
import logdate.client.feature.location.timeline.generated.resources.history_pause_recording
import logdate.client.feature.location.timeline.generated.resources.history_remember_day_title
import org.jetbrains.compose.resources.stringResource

/**
 * Walks a person through the access that recording needs, one step at a time.
 *
 * Every location prompt on the Places screen starts here, so the background-location disclosure in
 * [HistoryRecordingAccess.disclosure] is always on screen before Android asks for access.
 */
@Composable
internal fun RememberDayDialog(
    access: HistoryRecordingAccess,
    recordingEnabled: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.history_remember_day_title), modifier = Modifier.headingText()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(UiText.Joined(listOfNotNull(access.disclosure, access.message), "\n\n").asString())
                Presence(value = access.openSettings) { open ->
                    TextButton(onClick = open) { Text(stringResource(Res.string.history_app_permission_settings)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (access.ready) {
                    onStart()
                    access.resolve()
                    onDismiss()
                } else {
                    access.resolve()
                }
            }) { Text(access.actionLabel.asString()) }
        },
        dismissButton = {
            TextButton(onClick = {
                if (recordingEnabled) onPause()
                onDismiss()
            }) {
                Text(stringResource(if (recordingEnabled) Res.string.history_pause_recording else Res.string.history_cancel))
            }
        },
    )
}
