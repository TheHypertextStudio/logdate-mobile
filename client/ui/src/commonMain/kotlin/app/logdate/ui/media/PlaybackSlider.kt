@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.media

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import app.logdate.ui.common.rememberControlledSliderState
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.duration_minutes
import logdate.client.ui.generated.resources.duration_minutes_seconds
import logdate.client.ui.generated.resources.duration_seconds
import logdate.client.ui.generated.resources.media_playback_position
import logdate.client.ui.generated.resources.media_playback_position_value
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The slider that shows and changes where a recording or video is.
 *
 * Every player uses this one, so a screen reader always says a time, such as "38 seconds of 2
 * minutes", and never a fraction.
 *
 * @param progress How far playback is, from 0 to 1.
 * @param onSeek Receives the new position, from 0 to 1.
 */
@Composable
fun PlaybackSlider(
    progress: Float,
    durationMs: Long,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onSeekFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
) {
    Slider(
        state = rememberControlledSliderState(progress.coerceIn(0f, 1f)),
        onValueChange = onSeek,
        onValueChangeFinished = onSeekFinished,
        enabled = durationMs > 0,
        colors = colors,
        modifier = modifier.playbackPosition(progress, durationMs),
    )
}

/** Names a slider or progress bar "Playback position" and says its time instead of a fraction. */
@Composable
fun Modifier.playbackPosition(
    progress: Float,
    durationMs: Long,
): Modifier {
    val name = stringResource(Res.string.media_playback_position)
    val elapsed = (progress.coerceIn(0f, 1f) * durationMs).toLong()
    val value = stringResource(Res.string.media_playback_position_value, spokenDuration(elapsed), spokenDuration(durationMs))
    return semantics {
        contentDescription = name
        stateDescription = value
    }
}

/**
 * Lets a screen reader or switch move a waveform that people drag, which has no slider of its own.
 *
 * Leave it off when a [PlaybackSlider] for the same recording is on the screen too.
 */
@Composable
fun Modifier.seekable(
    progress: Float,
    durationMs: Long,
    onSeek: (Float) -> Unit,
): Modifier =
    playbackPosition(progress, durationMs).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
        setProgress { target ->
            onSeek(target.coerceIn(0f, 1f))
            true
        }
    }

/** A length of time in words, such as "1 minute 9 seconds". A screen reader can't make sense of "1:09". */
@Composable
fun spokenDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000).coerceAtLeast(0).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val spokenSeconds = pluralStringResource(Res.plurals.duration_seconds, seconds, seconds)
    if (minutes == 0) return spokenSeconds
    val spokenMinutes = pluralStringResource(Res.plurals.duration_minutes, minutes, minutes)
    return if (seconds == 0) spokenMinutes else stringResource(Res.string.duration_minutes_seconds, spokenMinutes, spokenSeconds)
}
