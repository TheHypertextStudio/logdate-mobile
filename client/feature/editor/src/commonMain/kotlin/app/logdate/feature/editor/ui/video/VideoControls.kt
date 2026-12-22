@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.formatMediaDuration
import app.logdate.ui.media.AutoHidingControls
import app.logdate.ui.media.PlaybackSlider
import app.logdate.ui.media.togglesControls
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.pause_video
import logdate.client.feature.editor.generated.resources.play_video
import logdate.client.ui.generated.resources.media_mute
import logdate.client.ui.generated.resources.media_unmute
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * Play, seek and mute, laid over a video on every platform.
 *
 * The controls sit in the middle of the picture, because the bottom edge belongs to the caption. A
 * tap on the picture shows or hides them, and [controls] decides when they hide on their own.
 */
@Composable
internal fun VideoControls(
    controls: AutoHidingControls,
    isPlaying: Boolean,
    isMuted: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onMutedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onSeekFinished: (() -> Unit)? = null,
) {
    val ink = MaterialTheme.colorScheme.onMediaScrim
    val buttonColors = IconButtonDefaults.iconButtonColors(contentColor = ink)
    Box(modifier.fillMaxSize().togglesControls(controls)) {
        Presence(visible = controls.visible, modifier = Modifier.fillMaxSize(), axis = PresenceAxis.None) {
            Column(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.mediaScrim).padding(horizontal = Spacing.md),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconButton(
                    onClick = {
                        controls.keepVisible()
                        onPlayPause()
                    },
                    colors = buttonColors,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) Res.string.pause_video else Res.string.play_video),
                        modifier = Modifier.size(40.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaybackSlider(
                        progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f,
                        durationMs = durationMs,
                        onSeek = { progress ->
                            controls.keepVisible()
                            onSeek((progress * durationMs).toLong())
                        },
                        onSeekFinished = onSeekFinished,
                        colors =
                            SliderDefaults.colors(
                                thumbColor = ink,
                                activeTrackColor = ink,
                                inactiveTrackColor = ink.copy(alpha = 0.3f),
                            ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatMediaDuration(positionMs, false),
                        color = ink,
                        style = MaterialTheme.typography.labelMedium,
                        // The slider already says the time in words.
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    IconButton(
                        onClick = {
                            controls.keepVisible()
                            onMutedChange(!isMuted)
                        },
                        colors = buttonColors,
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(if (isMuted) UiRes.string.media_unmute else UiRes.string.media_mute),
                        )
                    }
                }
            }
        }
    }
}
