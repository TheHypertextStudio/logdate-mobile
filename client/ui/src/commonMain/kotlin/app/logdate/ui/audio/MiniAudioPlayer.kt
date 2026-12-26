@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.ui.audio.waveform.SoundWaveform
import app.logdate.ui.common.clickableButton
import app.logdate.ui.media.formatPlaybackTime
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.open_audio_note
import logdate.client.ui.generated.resources.playing_audio_note
import logdate.client.ui.generated.resources.stop_playback
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * Keeps a recording playing in reach while someone browses.
 *
 * It arrives when the recording's own play button leaves the screen, and goes when that button is back,
 * the recording ends, or someone stops it. A tap opens the recording. Choosing where the sound plays is
 * on the full player and on the recording's card.
 *
 * @param onOpenFullPlayer Opens the recording that is playing.
 */
@Composable
fun MiniAudioPlayer(
    onOpenFullPlayer: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback = LocalAudioPlaybackState.current
    val hasEnded = !playback.isPlaying && playback.progress >= 1f
    val away = playback.takeIf { it.currentlyPlayingId != null && !hasEnded && it.currentlyPlayingId !in it.inView }
    Presence(value = away, modifier = modifier) { shown ->
        MiniAudioPlayerContent(shown, onOpen = { shown.currentlyPlayingId?.let(onOpenFullPlayer) })
    }
}

@Composable
private fun MiniAudioPlayerContent(
    playback: AudioPlaybackState,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(CORNER)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = shape,
        modifier =
            Modifier
                .padding(vertical = Spacing.sm)
                .widthIn(max = MAX_WIDTH)
                .fillMaxWidth()
                .testTag("mini-audio-player")
                .clip(shape)
                .clickableButton(onClickLabel = stringResource(Res.string.open_audio_note), onClick = onOpen),
    ) {
        BoxWithConstraints(Modifier.heightIn(min = 64.dp), contentAlignment = Alignment.CenterStart) {
            // On a phone the words need the room more than the beads do.
            val waveformWidth = if (maxWidth < 420.dp) 64.dp else 128.dp
            val roomForWaveform = maxWidth >= 320.dp && LocalDensity.current.fontScale < 1.5f
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = Spacing.xs, top = Spacing.sm, bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlayPauseButton(
                    isPlaying = playback.isPlaying,
                    onClick = playback::togglePlayback,
                    size = PlayPauseButtonSize.Small,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = playback.displayInfo.title ?: stringResource(Res.string.playing_audio_note),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatPlaybackTime((playback.duration.inWholeMilliseconds * playback.progress.coerceIn(0f, 1f)).toLong()),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (roomForWaveform) MiniWaveform(playback, Modifier.size(waveformWidth, 36.dp))
                IconButton(onClick = playback.stop) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(Res.string.stop_playback),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/** The recording's own beads. They only show the place, because they are too small to drag. */
@Composable
private fun MiniWaveform(
    playback: AudioPlaybackState,
    modifier: Modifier = Modifier,
) {
    SoundWaveform(
        amplitudes = rememberWaveform(playback.currentUri.orEmpty(), playback.duration.inWholeMilliseconds),
        progress = playback.progress,
        isPlaying = playback.isPlaying,
        modifier = modifier,
    )
}

private fun AudioPlaybackState.togglePlayback() {
    val noteId = currentlyPlayingId
    val uri = currentUri
    when {
        isPlaying -> pause()
        noteId != null && uri != null -> play(noteId, uri, displayInfo)
    }
}

private val CORNER = 32.dp
private val MAX_WIDTH = 560.dp
