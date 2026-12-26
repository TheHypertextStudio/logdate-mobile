@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)

package app.logdate.feature.journals.ui.detail

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.audio.AudioLabelResolver
import app.logdate.feature.editor.audio.formatAudioLabel
import app.logdate.ui.audio.AudioPlaybackDisplayInfo
import app.logdate.ui.audio.LocalAudioPlaybackState
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.PlayPauseButtonSize
import app.logdate.ui.audio.playsInView
import app.logdate.ui.audio.rememberSoundTitle
import app.logdate.ui.audio.rememberWaveform
import app.logdate.ui.audio.waveform.SoundWaveform
import app.logdate.ui.common.AspectRatios
import app.logdate.ui.common.MarkdownPreviewText
import app.logdate.ui.common.MarkdownText
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.theme.Spacing
import logdate.client.feature.journal.generated.resources.Res
import logdate.client.feature.journal.generated.resources.audio_output
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TextEntryCard(
    entry: EntryDisplayData.TextEntry,
    onClick: () -> Unit,
    onRemoveFromJournal: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    InlineEntryCardShell(
        timestamp = entry.timestamp,
        capturedOnWatch = entry.capturedOnWatch,
        capturedDuring = entry.capturedDuring,
        onClick = {
            if (expanded) onClick() else expanded = true
        },
        onRemoveFromJournal = onRemoveFromJournal,
        modifier = modifier,
        cardModifier = cardModifier,
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .animateContentSize()
                    .heightIn(min = 40.dp),
        ) {
            ContentSwap(targetState = expanded) { showFull ->
                if (showFull) {
                    MarkdownText(
                        content = entry.content,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    MarkdownPreviewText(
                        content = entry.content,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ImageEntryCard(
    entry: EntryDisplayData.ImageEntry,
    onClick: () -> Unit,
    onRemoveFromJournal: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
) {
    VerticalEntryCardShell(
        timestamp = entry.timestamp,
        capturedOnWatch = entry.capturedOnWatch,
        capturedDuring = entry.capturedDuring,
        onClick = onClick,
        onRemoveFromJournal = onRemoveFromJournal,
        modifier = modifier,
        cardModifier = cardModifier,
        contentPadding = 0.dp,
    ) {
        JournalPhotoContent(entry)
    }
}

@Composable
internal fun VideoEntryCard(
    entry: EntryDisplayData.VideoEntry,
    onClick: () -> Unit,
    onRemoveFromJournal: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
) {
    VerticalEntryCardShell(
        timestamp = entry.timestamp,
        capturedOnWatch = entry.capturedOnWatch,
        capturedDuring = entry.capturedDuring,
        onClick = onClick,
        onRemoveFromJournal = onRemoveFromJournal,
        modifier = modifier,
        cardModifier = cardModifier,
        contentPadding = 0.dp,
    ) {
        JournalPresentedMedia(
            mediaRef = entry.mediaRef,
            kind = NoteMediaKind.Video,
            caption = entry.caption,
            contentDescription = mediaDescription(isVideo = true, altText = entry.altText, capturedAt = entry.timestamp),
            presentation = entry.presentation,
            edgeToEdgeRatio = AspectRatios.RATIO_16_9,
        )
    }
}

@Composable
internal fun AudioEntryCard(
    entry: EntryDisplayData.AudioEntry,
    onClick: () -> Unit,
    onRemoveFromJournal: () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
) {
    val audioPlaybackState = LocalAudioPlaybackState.current
    val isCurrentEntry = audioPlaybackState.currentlyPlayingId == entry.id
    val isEntryPlaying = isCurrentEntry && audioPlaybackState.isPlaying

    val labelResolver = remember { AudioLabelResolver() }
    val labelResult =
        remember(entry.timestamp, entry.locationName) {
            labelResolver.resolve(
                createdAt = entry.timestamp,
                locationName = entry.locationName,
            )
        }
    val resolvedTitle = rememberSoundTitle(entry.id, unlessSpoken = true) ?: formatAudioLabel(labelResult)

    val amplitudes = rememberWaveform(entry.mediaRef, entry.durationMs)

    InlineEntryCardShell(
        timestamp = entry.timestamp,
        capturedOnWatch = entry.capturedOnWatch,
        capturedDuring = entry.capturedDuring,
        onClick = onClick,
        onRemoveFromJournal = onRemoveFromJournal,
        modifier = modifier.playsInView(entry.id),
        cardModifier = cardModifier,
    ) {
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val stackRouteControls = maxWidth < 360.dp && isCurrentEntry
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayPauseButton(
                        isPlaying = isEntryPlaying,
                        onClick = {
                            if (isEntryPlaying) {
                                audioPlaybackState.pause()
                            } else {
                                audioPlaybackState.play(
                                    entry.id,
                                    entry.mediaRef,
                                    AudioPlaybackDisplayInfo(
                                        title = resolvedTitle,
                                        subtitle = if (entry.durationMs > 0) formatPlaybackTime(entry.durationMs) else null,
                                    ),
                                )
                            }
                        },
                        size = PlayPauseButtonSize.Small,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(),
                        modifier = Modifier.testTag("journal-audio-playback-button"),
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        SoundWaveform(
                            amplitudes = amplitudes,
                            progress = if (isCurrentEntry) audioPlaybackState.progress else 0f,
                            isPlaying = isEntryPlaying,
                            modifier = Modifier.fillMaxWidth().height(40.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Presence(visible = entry.durationMs > 0) {
                            Text(
                                text = formatPlaybackTime(entry.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Presence(visible = isCurrentEntry && !stackRouteControls, axis = PresenceAxis.Horizontal) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(Spacing.sm))
                            MediaDeviceSelector(
                                selection = audioPlaybackState.outputSelection,
                                onDeviceSelected = audioPlaybackState.selectOutputDevice,
                                label = stringResource(Res.string.audio_output),
                                modifier = Modifier.widthIn(max = 160.dp),
                            )
                        }
                    }
                }
                Presence(visible = stackRouteControls) {
                    MediaDeviceSelector(
                        selection = audioPlaybackState.outputSelection,
                        onDeviceSelected = audioPlaybackState.selectOutputDevice,
                        label = stringResource(Res.string.audio_output),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// endregion

// region Entry card shell

/*
 * Card wrapper for entry types that display media content filling the width.
 * Renders a timestamp label above the card, media content, and an overflow menu.
 */
