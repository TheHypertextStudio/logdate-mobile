package app.logdate.wear.v2.recorder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.logdate.client.media.audio.asSound
import app.logdate.ui.audio.waveform.LiveSoundRing
import app.logdate.wear.presentation.audio.components.recordingBeadColors

/** The recording as beads around the edge of the screen, newest at the top. They turn quiet while it is [paused]. */
@Composable
internal fun RecordingRing(
    levels: List<Float>,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    LiveSoundRing(
        levels = remember(levels) { levels.asSound() },
        isRecording = !paused,
        colors = recordingBeadColors(),
        modifier = modifier.testTag(RecorderTags.RING),
    )
}
