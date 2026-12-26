@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio.expansion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.awareness.daylight.stringRes
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.device.MediaDeviceSelectionUiState
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.PlayPauseButtonSize
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.common.headingText
import app.logdate.ui.media.MediaDeviceSelector
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.audio_output
import logdate.client.feature.editor.generated.resources.skip_back_10_seconds
import logdate.client.feature.editor.generated.resources.skip_forward_10_seconds
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

private val RecordingMaxWidth = 720.dp
private val WaveformMaxHeight = 200.dp
private val WaveformMinHeight = 72.dp

/** When the recording was made, its waveform, and how much of it has been heard. */
@Composable
internal fun ImmersiveAudioRecordingPane(
    amplitudes: List<SoundSample>,
    progress: Float,
    isPlaying: Boolean,
    daylightPeriod: DaylightPeriod,
    durationMs: Long,
    createdAt: Instant,
    detectedSounds: List<String>,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatDateLocalized(createdAt.toLocalDateTime(TimeZone.currentSystemDefault()).date),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Normal),
            textAlign = TextAlign.Center,
            modifier = Modifier.headingText(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
            modifier = Modifier.padding(top = Spacing.xs),
        ) {
            Text(text = createdAt.clockTime(), style = MaterialTheme.typography.bodyLarge)
            Text(text = stringResource(daylightPeriod.stringRes), style = MaterialTheme.typography.bodyLarge)
        }
        Presence(visible = detectedSounds.isNotEmpty()) {
            AmbientSoundChips(sounds = detectedSounds, modifier = Modifier.padding(top = Spacing.lg))
        }

        Spacer(Modifier.height(Spacing.xl))

        SoundScrubber(
            amplitudes = amplitudes,
            progress = progress,
            durationMs = durationMs,
            onSeek = onSeek,
            isPlaying = isPlaying,
            beadWidth = SoundWaveformDefaults.LargeBeadWidth,
            colors = SoundWaveformDefaults.colors(ink = LocalContentColor.current),
            modifier =
                Modifier
                    .widthIn(max = RecordingMaxWidth)
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = WaveformMinHeight, max = WaveformMaxHeight),
        )
        // The waveform already says both times.
        Row(
            modifier =
                Modifier
                    .widthIn(max = RecordingMaxWidth)
                    .fillMaxWidth()
                    .padding(top = Spacing.sm)
                    .clearAndSetSemantics { },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatPlaybackTime((progress * durationMs).toLong()), style = MaterialTheme.typography.titleMedium)
            Text(formatPlaybackTime(durationMs), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Play, skip, and where the recording plays. These hide together while it plays. */
@Composable
internal fun ImmersiveAudioControlsPane(
    isPlaying: Boolean,
    controlsVisible: Boolean,
    outputSelection: MediaDeviceSelectionUiState?,
    onPlayPause: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onOutputDeviceSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Presence(visible = controlsVisible, axis = PresenceAxis.None) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onSkipBack, modifier = Modifier.size(56.dp)) {
                        Icon(
                            painter = PlatformIcons.replay10(),
                            contentDescription = stringResource(Res.string.skip_back_10_seconds),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    PlayPauseButton(isPlaying = isPlaying, onClick = onPlayPause, size = PlayPauseButtonSize.Large)
                    IconButton(onClick = onSkipForward, modifier = Modifier.size(56.dp)) {
                        Icon(
                            painter = PlatformIcons.forward10(),
                            contentDescription = stringResource(Res.string.skip_forward_10_seconds),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }

                Presence(value = outputSelection) { selection ->
                    MediaDeviceSelector(
                        selection = selection,
                        onDeviceSelected = onOutputDeviceSelected,
                        label = stringResource(Res.string.audio_output),
                        colors =
                            AssistChipDefaults.assistChipColors(
                                labelColor = LocalContentColor.current,
                                leadingIconContentColor = LocalContentColor.current,
                                trailingIconContentColor = LocalContentColor.current,
                            ),
                        modifier = Modifier.padding(top = Spacing.md).widthIn(max = 240.dp),
                    )
                }
            }
        }
    }
}

/** The sounds that the on-device tagger heard in this recording, such as rain or birds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmbientSoundChips(
    sounds: List<String>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        for (sound in sounds) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = sound,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
