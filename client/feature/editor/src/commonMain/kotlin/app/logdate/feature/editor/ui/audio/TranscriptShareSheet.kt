@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.sharing.SharingLauncher
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.platform.plainTextClipEntry
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.copy_transcript_action
import logdate.client.feature.editor.generated.resources.copy_transcript_copied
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
    transcript: ShareableTranscript,
    sharingLauncher: SharingLauncher,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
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
            onCopied = onCopied,
        )
    }
}

/**
 * Content body of [TranscriptShareSheet], shared with offscreen preview rendering and UI tests.
 */
@Composable
internal fun TranscriptShareSheetContent(
    transcript: ShareableTranscript,
    sharingLauncher: SharingLauncher,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onCopied: () -> Unit = {},
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(transcript) { mutableStateOf(false) }

    val formattedTranscript =
        remember(transcript) {
            transcript.formatForSharing()
        }
    val previewBody =
        remember(transcript) {
            transcript.formatBody()
        }
    val shareableAudioUri =
        transcript.audioUri?.trim()?.takeIf { it.isNotEmpty() && sharingLauncher.canShareMedia }
    val chooserTitle = stringResource(Res.string.share_transcript_sheet_title)
    val shareTitle = transcript.title?.trim()?.takeIf(String::isNotEmpty)
    val shareDate = transcript.date?.trim()?.takeIf(String::isNotEmpty)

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

        Presence(value = previewBody) { body ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 4.dp, end = 8.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Presence(value = shareTitle) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Presence(value = shareDate) { date ->
                                Text(
                                    text = date,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Presence(value = formattedTranscript) { text ->
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(plainTextClipEntry(text))
                                        copied = true
                                        onCopied()
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("share_option_copy"),
                            ) {
                                ContentSwap(targetState = copied) { isCopied ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            painter = if (isCopied) PlatformIcons.check() else PlatformIcons.copy(),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text =
                                                stringResource(
                                                    if (isCopied) {
                                                        Res.string.copy_transcript_copied
                                                    } else {
                                                        Res.string.copy_transcript_action
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    )
                }
            }
        }

        val actionCount = (if (formattedTranscript != null) 1 else 0) + (if (shareableAudioUri != null) 1 else 0)
        val audioIndex = if (formattedTranscript != null) 1 else 0
        val itemColors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surface,
                leadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = PresenceArrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            Presence(value = formattedTranscript) { text ->
                SegmentedListItem(
                    onClick = {
                        sharingLauncher.shareContent(
                            text = text,
                            title = shareTitle,
                            chooserTitle = chooserTitle,
                        )
                        onDismiss()
                    },
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = actionCount.coerceAtLeast(1)),
                    modifier = Modifier.fillMaxWidth().testTag("share_option_transcript"),
                    leadingContent = {
                        Icon(
                            painter = PlatformIcons.text(),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    supportingContent = { Text(stringResource(Res.string.share_transcript_option_description)) },
                    colors = itemColors,
                ) {
                    Text(stringResource(Res.string.share_transcript_option))
                }
            }

            Presence(value = shareableAudioUri) { uri ->
                SegmentedListItem(
                    onClick = {
                        sharingLauncher.shareContent(
                            mediaUris = listOf(uri),
                            title = shareTitle,
                            chooserTitle = chooserTitle,
                        )
                        onDismiss()
                    },
                    shapes = ListItemDefaults.segmentedShapes(index = audioIndex, count = actionCount.coerceAtLeast(1)),
                    modifier = Modifier.fillMaxWidth().testTag("share_option_audio"),
                    leadingContent = {
                        Icon(
                            painter = PlatformIcons.audioFile(),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    supportingContent = { Text(stringResource(Res.string.share_audio_option_description)) },
                    colors = itemColors,
                ) {
                    Text(stringResource(Res.string.share_audio_option))
                }
            }
        }
    }
}
