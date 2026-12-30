@file:OptIn(ExperimentalMaterial3Api::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.sharing.SharingLauncher
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.platform.plainTextClipEntry
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.copy_transcript_copied
import logdate.client.feature.editor.generated.resources.copy_transcript_option
import logdate.client.feature.editor.generated.resources.copy_transcript_option_description
import logdate.client.feature.editor.generated.resources.share_audio_and_transcript_option
import logdate.client.feature.editor.generated.resources.share_audio_and_transcript_option_description
import logdate.client.feature.editor.generated.resources.share_audio_option
import logdate.client.feature.editor.generated.resources.share_audio_option_description
import logdate.client.feature.editor.generated.resources.share_transcript_option
import logdate.client.feature.editor.generated.resources.share_transcript_option_description
import logdate.client.feature.editor.generated.resources.share_transcript_sheet_title
import org.jetbrains.compose.resources.stringResource

/**
 * Modal bottom sheet presenting Google-Recorder-style sharing actions for a voice recording's
 * transcript and optional audio file.
 */
@Composable
fun TranscriptShareSheet(
    transcript: String,
    sharingLauncher: SharingLauncher,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    audioUri: String? = null,
    title: String? = null,
    date: String? = null,
    onCopied: () -> Unit = {},
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    PlatformSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
    ) {
        TranscriptShareSheetContent(
            transcript = transcript,
            sharingLauncher = sharingLauncher,
            onDismiss = onDismiss,
            audioUri = audioUri,
            title = title,
            date = date,
            onCopied = onCopied,
        )
    }
}

/**
 * Content body of [TranscriptShareSheet], shared with offscreen preview rendering and UI tests.
 */
@Composable
internal fun TranscriptShareSheetContent(
    transcript: String,
    sharingLauncher: SharingLauncher,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    audioUri: String? = null,
    title: String? = null,
    date: String? = null,
    onCopied: () -> Unit = {},
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(transcript, title, date) { mutableStateOf(false) }

    val formattedTranscript =
        remember(transcript, title, date) {
            TranscriptShareFormatter.format(
                transcript = transcript,
                title = title,
                date = date,
            )
        }
    val previewBody =
        remember(transcript) {
            TranscriptShareFormatter.format(transcript = transcript).orEmpty()
        }
    val metadataLine =
        remember(title, date) {
            listOfNotNull(
                title?.trim()?.takeIf(String::isNotEmpty),
                date?.trim()?.takeIf(String::isNotEmpty),
            ).joinToString(separator = " \u00B7 ")
        }
    val shareableAudioUri = audioUri?.trim()?.takeIf { it.isNotEmpty() && sharingLauncher.canShareMedia }
    val chooserTitle = stringResource(Res.string.share_transcript_sheet_title)
    val shareTitle = title?.trim()?.takeIf(String::isNotEmpty)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        verticalArrangement = PresenceArrangement.spacedBy(16.dp),
    ) {
        Text(
            text = chooserTitle,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.headingText(),
        )

        Presence(value = previewBody.takeIf(String::isNotEmpty)) { body ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = PresenceArrangement.spacedBy(6.dp),
                ) {
                    Presence(value = metadataLine.takeIf(String::isNotEmpty)) { meta ->
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = PresenceArrangement.spacedBy(8.dp),
        ) {
            Presence(value = formattedTranscript) { text ->
                TranscriptShareActionRow(
                    title = stringResource(Res.string.share_transcript_option),
                    description = stringResource(Res.string.share_transcript_option_description),
                    icon = PlatformIcons.text(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    rowColor = MaterialTheme.colorScheme.surface,
                    testTag = "share_option_transcript",
                    onClick = {
                        sharingLauncher.shareContent(
                            text = text,
                            title = shareTitle,
                            chooserTitle = chooserTitle,
                        )
                        onDismiss()
                    },
                )
            }

            Presence(value = formattedTranscript) { text ->
                TranscriptShareActionRow(
                    title = stringResource(Res.string.copy_transcript_option),
                    description =
                        if (copied) {
                            stringResource(Res.string.copy_transcript_copied)
                        } else {
                            stringResource(Res.string.copy_transcript_option_description)
                        },
                    icon = PlatformIcons.copy(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    rowColor = MaterialTheme.colorScheme.surface,
                    trailingCopied = copied,
                    testTag = "share_option_copy",
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(plainTextClipEntry(text))
                            copied = true
                            onCopied()
                        }
                    },
                )
            }

            Presence(value = shareableAudioUri) { uri ->
                TranscriptShareActionRow(
                    title = stringResource(Res.string.share_audio_option),
                    description = stringResource(Res.string.share_audio_option_description),
                    icon = PlatformIcons.audioFile(),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    rowColor = MaterialTheme.colorScheme.surface,
                    testTag = "share_option_audio",
                    onClick = {
                        sharingLauncher.shareContent(
                            mediaUris = listOf(uri),
                            title = shareTitle,
                            chooserTitle = chooserTitle,
                        )
                        onDismiss()
                    },
                )
            }

            val audioAndTranscript =
                if (shareableAudioUri != null && formattedTranscript != null) {
                    shareableAudioUri to formattedTranscript
                } else {
                    null
                }
            Presence(value = audioAndTranscript) { (uri, text) ->
                TranscriptShareActionRow(
                    title = stringResource(Res.string.share_audio_and_transcript_option),
                    description = stringResource(Res.string.share_audio_and_transcript_option_description),
                    icon = PlatformIcons.share(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    rowColor = MaterialTheme.colorScheme.surface,
                    testTag = "share_option_audio_and_transcript",
                    onClick = {
                        sharingLauncher.shareContent(
                            text = text,
                            mediaUris = listOf(uri),
                            title = shareTitle,
                            chooserTitle = chooserTitle,
                        )
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun TranscriptShareActionRow(
    title: String,
    description: String,
    icon: Painter,
    containerColor: Color,
    contentColor: Color,
    rowColor: Color,
    testTag: String,
    onClick: () -> Unit,
    trailingCopied: Boolean = false,
) {
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(20.dp))
                .testTag(testTag)
                .clickableButton(onClickLabel = title, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = rowColor,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = PresenceArrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(containerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (trailingCopied) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
            Presence(visible = trailingCopied, axis = PresenceAxis.Horizontal) {
                Icon(
                    painter = PlatformIcons.check(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
