package app.logdate.feature.editor.ui.image

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.common.AlertDialog
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.media_describe_photo
import logdate.client.feature.editor.generated.resources.media_describe_video
import logdate.client.feature.editor.generated.resources.media_description_field
import logdate.client.feature.editor.generated.resources.media_description_help
import logdate.client.feature.editor.generated.resources.media_edit_description
import logdate.client.feature.editor.generated.resources.photo_edge_to_edge
import logdate.client.feature.editor.generated.resources.photo_framed
import logdate.client.ui.generated.resources.common_cancel
import logdate.client.ui.generated.resources.common_save
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * The choices every photo and video menu shares: its two looks, and its description for people who
 * can't see it. Put them in a dropdown menu, and show [MediaDescriptionDialog] from [onDescribe],
 * outside the menu, because the menu closes first.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MediaMenuItems(
    presentation: PhotoPresentation,
    onPresentationChange: (PhotoPresentation) -> Unit,
    isVideo: Boolean,
    altText: String,
    onDescribe: () -> Unit,
) {
    PhotoPresentation.entries.forEach { choice ->
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        when (choice) {
                            PhotoPresentation.Framed -> Res.string.photo_framed
                            PhotoPresentation.EdgeToEdge -> Res.string.photo_edge_to_edge
                        },
                    ),
                )
            },
            trailingIcon = {
                Presence(visible = presentation == choice, axis = PresenceAxis.None) {
                    Icon(PlatformIcons.check(), contentDescription = null)
                }
            },
            onClick = { onPresentationChange(choice) },
        )
    }
    DropdownMenuItem(
        text = { Text(mediaDescriptionTitle(isVideo, altText)) },
        onClick = onDescribe,
        modifier = Modifier.testTag("describe_media"),
    )
}

/**
 * Asks what a photo or video shows. The answer is read aloud by screen readers and is never drawn,
 * which the dialog says, so nobody mistakes it for a caption.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun MediaDescriptionDialog(
    isVideo: Boolean,
    altText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var words by rememberSaveable { mutableStateOf(altText) }
    val title = mediaDescriptionTitle(isVideo, altText)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, modifier = Modifier.headingText()) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(Res.string.media_description_help))
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it.take(MAX_DESCRIPTION_LENGTH) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .focusRequester(focus)
                            .testTag("media_description"),
                    label = { Text(stringResource(Res.string.media_description_field)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiRes.string.common_cancel)) } },
        confirmButton = {
            TextButton(onClick = { onSave(words.trim()) }, modifier = Modifier.testTag("save_media_description")) {
                Text(stringResource(UiRes.string.common_save))
            }
        },
    )
}

@Composable
private fun mediaDescriptionTitle(
    isVideo: Boolean,
    altText: String,
): String =
    stringResource(
        when {
            altText.isNotBlank() -> Res.string.media_edit_description
            isVideo -> Res.string.media_describe_video
            else -> Res.string.media_describe_photo
        },
    )

/** Reads [altText] aloud for a player that has no description of its own. Does nothing without one. */
internal fun Modifier.describedAs(altText: String): Modifier = if (altText.isBlank()) this else semantics { contentDescription = altText }

/** The longest description LogDate's shared format accepts. */
private const val MAX_DESCRIPTION_LENGTH = 2000
