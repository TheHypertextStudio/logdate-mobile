@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.sharing.ShareAction
import app.logdate.client.sharing.SharingLauncher
import app.logdate.ui.common.ClassicListItem
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.PlatformSheet
import app.logdate.ui.platform.plainTextClipEntry
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlinx.coroutines.launch
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.copy_transcript_action
import logdate.client.feature.editor.generated.resources.copy_transcript_chooser_action
import logdate.client.feature.editor.generated.resources.copy_transcript_copied
import logdate.client.feature.editor.generated.resources.print_transcript_action
import logdate.client.feature.editor.generated.resources.share_audio_option
import logdate.client.feature.editor.generated.resources.share_audio_option_description
import logdate.client.feature.editor.generated.resources.share_transcript_option
import logdate.client.feature.editor.generated.resources.share_transcript_option_description
import logdate.client.feature.editor.generated.resources.share_transcript_sheet_title
import org.jetbrains.compose.resources.stringResource

/**
 * Modal bottom sheet presenting Material 3 Expressive sharing actions for a voice recording's
 * transcript and optional audio file, passing secondary actions such as Copy and Print into the
 * native platform sharesheet.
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
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
    val reduceMotion by rememberSystemReduceMotion()
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val copyContainerColor by animateColorAsState(
        targetValue = if (copied) scheme.primary else scheme.surfaceBright,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "transcriptCopyContainer",
    )
    val copyContentColor by animateColorAsState(
        targetValue = if (copied) scheme.onPrimary else scheme.onSurface,
        animationSpec = if (reduceMotion) snap() else motion.fastEffectsSpec(),
        label = "transcriptCopyContent",
    )

    val formattedTranscript = remember(transcript) { transcript.formatForSharing() }
    val previewBody = remember(transcript) { transcript.formatBody() }
    val shareableAudioUri = transcript.audioUri?.trim()?.takeIf { it.isNotEmpty() && sharingLauncher.canShareMedia }
    val chooserTitle = stringResource(Res.string.share_transcript_sheet_title)
    val shareTranscriptLabel = stringResource(Res.string.share_transcript_option)
    val shareAudioLabel = stringResource(Res.string.share_audio_option)
    val copyChooserLabel = stringResource(Res.string.copy_transcript_chooser_action)
    val printLabel = stringResource(Res.string.print_transcript_action)
    val shareTitle = transcript.title?.trim()?.takeIf(String::isNotEmpty)
    val shareDate = transcript.date?.trim()?.takeIf(String::isNotEmpty)
    val copyButtonHeight = ButtonDefaults.ExtraSmallContainerHeight

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        verticalArrangement = PresenceArrangement.spacedBy(16.dp),
    ) {
        Text(
            text = chooserTitle,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = scheme.onSurface,
            modifier = Modifier.headingText().padding(horizontal = 4.dp),
        )

        Presence(value = previewBody) { body ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = PresenceArrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = PresenceArrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Presence(value = shareTitle) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Presence(value = shareDate) { date ->
                                Text(
                                    text = date,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Presence(value = formattedTranscript) { text ->
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(plainTextClipEntry(text))
                                        copied = true
                                        onCopied()
                                    }
                                },
                                shapes = ButtonDefaults.shapesFor(copyButtonHeight),
                                colors =
                                    ButtonDefaults.filledTonalButtonColors(
                                        containerColor = copyContainerColor,
                                        contentColor = copyContentColor,
                                    ),
                                contentPadding = ButtonDefaults.contentPaddingFor(copyButtonHeight),
                                modifier = Modifier.heightIn(min = copyButtonHeight).testTag("share_option_copy"),
                            ) {
                                ContentSwap(targetState = copied) { isCopied ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            painter = if (isCopied) PlatformIcons.check() else PlatformIcons.copy(),
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.ExtraSmallIconSize),
                                        )
                                        Spacer(Modifier.width(ButtonDefaults.ExtraSmallIconSpacing))
                                        Text(
                                            text =
                                                stringResource(
                                                    if (isCopied) {
                                                        Res.string.copy_transcript_copied
                                                    } else {
                                                        Res.string.copy_transcript_action
                                                    },
                                                ),
                                            style = ButtonDefaults.textStyleFor(copyButtonHeight),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                        color = scheme.onSecondaryContainer,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val itemColors =
            ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = scheme.onSurface,
                supportingColor = scheme.onSurfaceVariant,
                leadingIconColor = scheme.onSurface,
                trailingIconColor = scheme.onSurfaceVariant,
            )

        MaterialContainer(
            modifier = Modifier.fillMaxWidth(),
            containerColor = scheme.surfaceContainer,
        ) {
            Presence(value = formattedTranscript) { text ->
                SurfaceItem(color = scheme.surfaceBright) {
                    ClassicListItem(
                        headlineContent = {
                            Text(
                                text = shareTranscriptLabel,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(Res.string.share_transcript_option_description),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        leadingContent = {
                            Icon(
                                painter = PlatformIcons.text(),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        colors = itemColors,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag("share_option_transcript")
                                .clickableButton(
                                    onClickLabel = shareTranscriptLabel,
                                    onClick = {
                                        sharingLauncher.shareContent(
                                            text = text,
                                            title = shareTitle,
                                            chooserTitle = chooserTitle,
                                            actions =
                                                buildList {
                                                    add(ShareAction.CopyText(copyChooserLabel, text))
                                                    shareableAudioUri?.let { uri ->
                                                        add(
                                                            ShareAction.ShareMedia(
                                                                shareAudioLabel,
                                                                listOf(uri),
                                                                shareTitle,
                                                                chooserTitle,
                                                            ),
                                                        )
                                                    }
                                                    add(ShareAction.PrintText(printLabel, text, shareTitle))
                                                },
                                        )
                                        onDismiss()
                                    },
                                ),
                    )
                }
            }

            Presence(value = shareableAudioUri) { uri ->
                SurfaceItem(color = scheme.surfaceBright) {
                    ClassicListItem(
                        headlineContent = {
                            Text(
                                text = shareAudioLabel,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(Res.string.share_audio_option_description),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        leadingContent = {
                            Icon(
                                painter = PlatformIcons.audioFile(),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        colors = itemColors,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .testTag("share_option_audio")
                                .clickableButton(
                                    onClickLabel = shareAudioLabel,
                                    onClick = {
                                        sharingLauncher.shareContent(
                                            mediaUris = listOf(uri),
                                            title = shareTitle,
                                            chooserTitle = chooserTitle,
                                            actions =
                                                buildList {
                                                    formattedTranscript?.let { text ->
                                                        add(ShareAction.CopyText(copyChooserLabel, text))
                                                        add(ShareAction.ShareText(shareTranscriptLabel, text, shareTitle, chooserTitle))
                                                        add(ShareAction.PrintText(printLabel, text, shareTitle))
                                                    }
                                                },
                                        )
                                        onDismiss()
                                    },
                                ),
                    )
                }
            }
        }
    }
}
