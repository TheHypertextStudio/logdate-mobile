@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.audio.expansion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.ui.audio.AudioTranscriptStatus
import app.logdate.ui.audio.PlayPauseButton
import app.logdate.ui.audio.PlayPauseButtonSize
import app.logdate.ui.audio.waveform.SoundScrubber
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing

private val RestingWaveformHeight = 48.dp
private val ExpandedWaveformHeight = 72.dp

/**
 * A recording in the timeline, a day or location history.
 *
 * What was said leads, or what was heard when nobody spoke, because a recording that says neither has to
 * be played to know anything about it. The
 * play button and waveform sit under them and stay in place when the card opens: the excerpt becomes
 * the whole transcript, the waveform grows, and it starts to accept seeking.
 *
 * The card body is not tappable. It sits inside a day that opens on tap, and a card that took that tap
 * would leave a day with only a recording no way to open.
 *
 * @param expanded shows the whole transcript and lets people move through the recording.
 * @param excerpt a short preview of the transcript, or null while there is none.
 * @param soundTitle what was heard, such as "Rain and birds". It shows when nothing was said.
 * @param playbackActions more controls for the recording, such as where it plays.
 */
@Composable
fun AudioNoteCard(
    amplitudes: List<SoundSample>,
    progress: Float,
    isPlaying: Boolean,
    durationMs: Long,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    excerpt: String? = null,
    transcript: String? = null,
    soundTitle: String? = null,
    isTranscribing: Boolean = false,
    onPlayPause: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    transcriptionStatus: TranscriptionStatus? = null,
    onRetryTranscription: (() -> Unit)? = null,
    playbackActions: @Composable () -> Unit = {},
) {
    val waveformHeight by animateDpAsState(
        targetValue = if (expanded) ExpandedWaveformHeight else RestingWaveformHeight,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "VoiceNoteWaveformHeight",
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
            modifier = Modifier.padding(Spacing.lg),
        ) {
            // Without words, the sounds heard name the recording. Without those either, the waveform and
            // length are the content, so there is no generic heading.
            Presence(value = soundTitle.takeIf { excerpt == null && transcript == null }) { sounds ->
                Text(text = sounds, style = MaterialTheme.typography.titleMedium)
            }
            Presence(value = if (expanded) transcript ?: excerpt else excerpt) { words ->
                ContentSwap(targetState = words, contentKey = { it }) { shown ->
                    Text(
                        text = shown,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = if (shown == transcript) Int.MAX_VALUE else EXCERPT_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AudioTranscriptStatus(transcriptionStatus, isTranscribing, onRetryTranscription)

            playbackActions()

            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                PlayPauseButton(
                    isPlaying = isPlaying,
                    onClick = onPlayPause,
                    size = PlayPauseButtonSize.Small,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(),
                )
                SoundScrubber(
                    amplitudes = amplitudes,
                    progress = progress,
                    // Until it opens, the waveform is a picture and taps on it open the day.
                    durationMs = if (expanded) durationMs else 0,
                    onSeek = onSeek,
                    isPlaying = isPlaying,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(waveformHeight)
                            .then(if (expanded) Modifier else Modifier.clearAndSetSemantics { }),
                )
                PlaybackTimes(progress, durationMs, showElapsed = expanded)
            }
        }
    }
}

/** The length of the recording, with how much has been heard above it while [showElapsed]. */
@Composable
private fun PlaybackTimes(
    progress: Float,
    durationMs: Long,
    showElapsed: Boolean,
) {
    Column(horizontalAlignment = Alignment.End) {
        Presence(visible = showElapsed) {
            Text(
                text = formatPlaybackTime((progress * durationMs).toLong()),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = formatPlaybackTime(durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val EXCERPT_LINES = 3
