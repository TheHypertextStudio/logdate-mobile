@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.audio.waveform.SoundWaveform
import app.logdate.ui.audio.waveform.SoundWaveformDefaults
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.share_transcript
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CompletedAudioTransport(
    durationMs: Long,
    isPlaying: Boolean,
    progress: Float,
    amplitudes: List<SoundSample>,
    onPlayPauseClicked: () -> Unit,
    onProgressChanged: ((Float) -> Unit)?,
    playbackModifier: Modifier,
    waveformModifier: Modifier,
    compact: Boolean = false,
    trailingActionInset: Dp = 0.dp,
    showShareTranscriptAction: Boolean = false,
    onShareTranscriptClicked: () -> Unit = {},
) {
    val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val shape = IconButtonDefaults.mediumSquareShape
    val containerSize = IconButtonDefaults.mediumContainerSize()
    val timingStyle = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr)
    val controlSize = containerSize.height
    val elapsed = formatPlaybackTime((durationMs * safeProgress).toLong())
    val total = formatPlaybackTime(durationMs)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(end = trailingActionInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Presence(visible = showShareTranscriptAction, axis = PresenceAxis.Horizontal) {
                IconButton(
                    onClick = onShareTranscriptClicked,
                    modifier = Modifier.padding(start = 4.dp).size(48.dp).testTag("share_transcript_button"),
                ) {
                    Icon(
                        painter = PlatformIcons.share(),
                        contentDescription = stringResource(Res.string.share_transcript),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = PresenceArrangement.spacedBy(4.dp)) {
                    Presence(visible = !compact, axis = PresenceAxis.Horizontal) {
                        Text("$elapsed /", style = timingStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        total,
                        style = timingStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("audio_block_duration"),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(end = trailingActionInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlayPauseButton(isPlaying = isPlaying, onClick = onPlayPauseClicked, modifier = playbackModifier)
            Box(
                Modifier
                    .weight(1f)
                    .height(controlSize)
                    .then(waveformModifier)
                    .testTag("completed_audio_waveform_surface")
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            ) {
                val waveform = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                val colors = SoundWaveformDefaults.colors(ink = MaterialTheme.colorScheme.onPrimaryContainer)
                // Seeking is offered by passing a callback, which the caller fixes.
                @StaticBranch(StaticBranchReason.OptionalSlot)
                if (onProgressChanged != null) {
                    SoundScrubber(
                        amplitudes = amplitudes,
                        progress = safeProgress,
                        durationMs = durationMs,
                        onSeek = onProgressChanged,
                        isPlaying = isPlaying,
                        colors = colors,
                        modifier = Modifier.testTag("completed_audio_waveform").then(waveform),
                    )
                } else {
                    SoundWaveform(
                        amplitudes = amplitudes,
                        progress = safeProgress,
                        isPlaying = isPlaying,
                        colors = colors,
                        modifier = Modifier.testTag("completed_audio_waveform").then(waveform),
                    )
                }
            }
        }
    }
}
