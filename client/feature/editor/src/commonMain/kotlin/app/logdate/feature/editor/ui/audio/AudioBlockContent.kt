package app.logdate.feature.editor.ui.audio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.client.media.audio.AudioPlaybackMetadata
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.transcription.TimedTranscript
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.client.sharing.NoOpSharingLauncher
import app.logdate.client.sharing.SharingLauncher
import app.logdate.feature.editor.ui.LocalSharedTransitionScope
import app.logdate.feature.editor.ui.editor.AudioBlockUiState
import app.logdate.ui.common.MarkdownText
import app.logdate.ui.common.clickableButton
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.audio_output
import logdate.client.feature.editor.generated.resources.play_from_this_phrase
import logdate.client.ui.generated.resources.common_delete
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Completed recording presentation. Media extraction and playback remain with the editor adapter. */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AudioBlockContent(
    block: AudioBlockUiState,
    isExpanded: Boolean,
    isPlaying: Boolean,
    timedTranscript: TimedTranscript? = null,
    onPlayPauseClicked: () -> Unit,
    onDeleteClicked: () -> Unit,
    onSeekPositionChanged: (Float) -> Unit,
    onSeekTimestampClicked: (Long) -> Unit,
    playbackProgress: Float = 0f,
    outputSelection: MediaDeviceSelectionUiState? = null,
    onOutputDeviceSelected: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    showDeleteAction: Boolean = true,
    waveformAmplitudes: List<SoundSample> = emptyList(),
    availableHeight: Dp = Dp.Infinity,
    cornerRadius: Dp = 32.dp,
    trailingActionInset: Dp = 0.dp,
    playbackMetadata: AudioPlaybackMetadata? = null,
    sharingLauncher: SharingLauncher = NoOpSharingLauncher,
    onShareTranscriptClicked: (() -> Unit)? = null,
) {
    val sharedScope = LocalSharedTransitionScope.current
    val content: @Composable SharedTransitionScope.() -> Unit = {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val transcriptHeightLimit = (maxWidth * .75f * LocalDensity.current.fontScale).coerceAtMost(400.dp)
            val blockHeightLimit = minOf(maxHeight, availableHeight, transcriptHeightLimit + 280.dp).coerceAtLeast(0.dp)
            AnimatedContent(targetState = isExpanded, label = "CompletedAudioExpansion") { expanded ->
                val playbackModifier =
                    Modifier.sharedElement(
                        rememberSharedContentState("play_pause_button_${block.id}"),
                        this@AnimatedContent,
                    )
                val waveformModifier =
                    Modifier.sharedElement(
                        rememberSharedContentState("waveform_${block.id}"),
                        this@AnimatedContent,
                    )
                if (expanded) {
                    ExpandedAudioContent(
                        block = block,
                        isPlaying = isPlaying,
                        progress = playbackProgress.coerceIn(0f, 1f),
                        timedTranscript = timedTranscript,
                        onPlayPauseClicked = onPlayPauseClicked,
                        onDeleteClicked = onDeleteClicked,
                        onProgressChanged = onSeekPositionChanged,
                        onSeekTimestampClicked = onSeekTimestampClicked,
                        outputSelection = outputSelection,
                        onOutputDeviceSelected = onOutputDeviceSelected,
                        waveformAmplitudes = waveformAmplitudes,
                        showDeleteAction = showDeleteAction,
                        playbackModifier = playbackModifier,
                        waveformModifier = waveformModifier,
                        heightLimit = blockHeightLimit,
                        transcriptHeightLimit = transcriptHeightLimit,
                        trailingActionInset = trailingActionInset,
                        transcriptRadius = cornerRadius,
                        playbackMetadata = playbackMetadata,
                        sharingLauncher = sharingLauncher,
                        onShareTranscriptClicked = onShareTranscriptClicked,
                    )
                } else {
                    CollapsedAudioContent(
                        block,
                        isPlaying,
                        timedTranscript,
                        onPlayPauseClicked,
                        waveformAmplitudes,
                        playbackModifier,
                        waveformModifier,
                        trailingActionInset,
                        cornerRadius,
                    )
                }
            }
        }
    }
    // The host provides a shared scope or it does not; that never changes while the block is on screen.
    @StaticBranch(StaticBranchReason.OptionalSlot)
    if (sharedScope == null) {
        SharedTransitionLayout(content = content)
    } else {
        content(sharedScope)
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun CollapsedAudioContent(
    block: AudioBlockUiState,
    isPlaying: Boolean,
    timedTranscript: TimedTranscript?,
    onPlayPauseClicked: () -> Unit,
    waveformAmplitudes: List<SoundSample>,
    playbackModifier: Modifier,
    waveformModifier: Modifier,
    trailingActionInset: Dp,
    transcriptRadius: Dp,
) {
    val transcriptText = timedTranscript?.plainText?.takeIf(String::isNotBlank) ?: block.transcription
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Presence(value = transcriptText.takeIf { it.isNotBlank() }) { transcript ->
            Surface(shape = RoundedCornerShape(transcriptRadius), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Text(
                    text = transcript,
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier.fillMaxWidth().padding(
                            start = 12.dp,
                            top = 12.dp,
                            end = 12.dp + trailingActionInset,
                            bottom = 12.dp,
                        ),
                )
            }
        }
        Box(Modifier.padding(12.dp)) {
            CompletedAudioTransport(
                block.duration,
                isPlaying,
                progress = 0f,
                amplitudes = waveformAmplitudes,
                onPlayPauseClicked = onPlayPauseClicked,
                onProgressChanged = null,
                playbackModifier = playbackModifier,
                waveformModifier = waveformModifier,
                compact = true,
                trailingActionInset = if (transcriptText.isBlank()) trailingActionInset else 0.dp,
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpandedAudioContent(
    block: AudioBlockUiState,
    isPlaying: Boolean,
    progress: Float,
    timedTranscript: TimedTranscript?,
    onPlayPauseClicked: () -> Unit,
    onDeleteClicked: () -> Unit,
    onProgressChanged: (Float) -> Unit,
    onSeekTimestampClicked: (Long) -> Unit,
    outputSelection: MediaDeviceSelectionUiState?,
    onOutputDeviceSelected: (String) -> Unit,
    waveformAmplitudes: List<SoundSample>,
    showDeleteAction: Boolean,
    playbackModifier: Modifier,
    waveformModifier: Modifier,
    heightLimit: Dp,
    transcriptHeightLimit: Dp,
    trailingActionInset: Dp,
    transcriptRadius: Dp,
    playbackMetadata: AudioPlaybackMetadata?,
    sharingLauncher: SharingLauncher,
    onShareTranscriptClicked: (() -> Unit)?,
) {
    var showShareSheet by remember(block.id) { mutableStateOf(false) }
    val utterances = timedTranscript?.utterances.orEmpty().filter { it.text.isNotBlank() }
    val shareTitle = playbackMetadata?.title ?: block.caption.takeIf { it.isNotBlank() }
    val shareDate = playbackMetadata?.subtitle
    val shareableTranscript =
        remember(utterances, timedTranscript, block.transcription, block.uri, shareTitle, shareDate) {
            if (utterances.isNotEmpty() && timedTranscript != null) {
                ShareableTranscript.fromTimedTranscript(
                    transcript = timedTranscript,
                    title = shareTitle,
                    date = shareDate,
                    audioUri = block.uri,
                )
            } else {
                ShareableTranscript.fromPlainText(
                    text = block.transcription,
                    title = shareTitle,
                    date = shareDate,
                    audioUri = block.uri,
                )
            }
        }
    val hasTranscript = shareableTranscript.hasContent
    val hasOutputChoice =
        outputSelection
            ?.devices
            ?.filter { it.isAvailable }
            ?.distinctBy { it.groupKey }
            ?.size
            ?.let { it > 1 } == true
    val density = LocalDensity.current
    val transcriptReserve =
        if (hasTranscript) {
            with(density) {
                MaterialTheme.typography.bodyLarge.lineHeight
                    .toDp()
            } + 32.dp
        } else {
            0.dp
        }
    val chromeHeight = (if (showDeleteAction) 48.dp else 0.dp) + (if (hasOutputChoice) 64.dp else 0.dp)
    val timingRowHeight =
        maxOf(
            with(density) {
                (
                    MaterialTheme.typography.labelSmall.lineHeight
                        .takeIf { it.isSp } ?: 16.sp
                ).toDp()
            },
            if (hasTranscript) 48.dp else 0.dp,
        )
    val minimumTransportHeight = timingRowHeight + 4.dp + IconButtonDefaults.mediumContainerSize().height
    val mustScroll = heightLimit < transcriptReserve + chromeHeight + minimumTransportHeight + 24.dp
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = heightLimit)
                .then(if (mustScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
    ) {
        Presence(visible = showDeleteAction) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ContentSwap(
                    targetState = block.caption.takeIf { it.isNotBlank() },
                    modifier = Modifier.weight(1f),
                    contentKey = { it != null },
                ) { caption ->
                    if (caption != null) {
                        MarkdownText(caption, textStyle = MaterialTheme.typography.bodyMedium)
                    } else {
                        Box(Modifier.fillMaxWidth())
                    }
                }
                IconButton(onClick = onDeleteClicked) {
                    Icon(PlatformIcons.delete(), stringResource(UiRes.string.common_delete))
                }
            }
        }
        Presence(visible = hasTranscript, modifier = if (mustScroll) Modifier else Modifier.weight(1f, fill = false)) {
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 132.dp, max = transcriptHeightLimit.coerceAtLeast(132.dp))
                        .testTag("completed_audio_transcript"),
                shape = RoundedCornerShape(transcriptRadius),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier =
                        Modifier.verticalScroll(rememberScrollState()).padding(
                            start = 16.dp,
                            top = 16.dp,
                            end =
                                16.dp + trailingActionInset,
                            bottom = 16.dp,
                        ),
                    verticalArrangement = PresenceArrangement.spacedBy(16.dp),
                ) {
                    // Plain words until timed phrases exist, then the phrases; the phrases keep their place as playback moves.
                    ContentSwap(targetState = utterances, contentKey = { it.isEmpty() }) { phrases ->
                        if (phrases.isEmpty()) {
                            Text(
                                block.transcription,
                                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                            )
                        } else {
                            val currentPositionMs = (block.duration * progress).toLong()
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                phrases.forEachIndexed { index, utterance ->
                                    val active = currentPositionMs >= utterance.startMs && currentPositionMs < utterance.endMs
                                    Row(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .testTag("completed_audio_phrase_$index")
                                                .semantics { selected = active }
                                                .clickableButton(
                                                    enabled = block.duration > 0,
                                                    onClickLabel = stringResource(Res.string.play_from_this_phrase),
                                                ) { onSeekTimestampClicked(utterance.startMs) },
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            utterance.text,
                                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Presence(value = outputSelection?.takeIf { hasOutputChoice }) { selection ->
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                MediaDeviceSelector(selection, onOutputDeviceSelected, label = stringResource(Res.string.audio_output))
            }
        }
        Box(Modifier.padding(12.dp)) {
            CompletedAudioTransport(
                block.duration,
                isPlaying,
                progress,
                waveformAmplitudes,
                onPlayPauseClicked,
                onProgressChanged,
                playbackModifier,
                waveformModifier,
                trailingActionInset = if (hasTranscript) 0.dp else trailingActionInset,
                showShareTranscriptAction = hasTranscript,
                onShareTranscriptClicked = {
                    if (onShareTranscriptClicked != null) {
                        onShareTranscriptClicked()
                    } else {
                        showShareSheet = true
                    }
                },
            )
        }
    }

    if (showShareSheet && hasTranscript) {
        TranscriptShareSheet(
            transcript = shareableTranscript,
            sharingLauncher = sharingLauncher,
            onDismiss = { showShareSheet = false },
        )
    }
}
