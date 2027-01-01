@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.audio.waveform

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import kotlin.math.PI

/**
 * A [LiveSoundWaveform] bent around the edge of a round screen, for a watch.
 *
 * The newest bead pops in at the top. Older ones move clockwise and fade out as they come back
 * around, so the ring turns for as long as sound comes in. Louder beads reach further toward the
 * middle, and pauses are dots on the edge. The ring settles and turns quiet while the recording is paused.
 *
 * This only draws, and it takes every color from [colors], so it works inside a Wear theme.
 *
 * @param levels how loud the last moments were, newest last.
 * @param reach how far the loudest bead comes in from the edge. Keep the screen's own content inside it.
 * @param inset the space between the beads and the edge of the screen.
 */
@Composable
fun LiveSoundRing(
    levels: List<SoundSample>,
    isRecording: Boolean,
    colors: SoundWaveformColors,
    modifier: Modifier = Modifier,
    beadWidth: Dp = SoundWaveformDefaults.BeadWidth,
    reach: Dp = SoundWaveformDefaults.RingReach,
    inset: Dp = SoundWaveformDefaults.RingInset,
) {
    val motion = rememberLiveBeadMotion(levels, isRecording, colors)
    Canvas(modifier) {
        val bead = beadWidth.toPx()
        val rim = size.minDimension / 2f - inset.toPx()
        val count = ringBeadCount(rim, bead)
        // One extra bead leaves at the end of the turn while the newest arrives at the top.
        val visible = levels.takeLast(count + 1)
        for (back in 0..count) {
            val look = motion.look(back, count, visible, colors)
            // An empty ring stays still, and its last dot would cover its first.
            val turn = if (visible.isEmpty()) back.toFloat() else look.age - 1f
            if (visible.isEmpty() && back == count) continue
            rotate(turn / count * FULL_TURN) { drawRimBead(bead, reach.toPx(), rim, look) }
        }
    }
}

/** Draws one bead at the top of the ring, growing from the rim toward the middle. */
private fun DrawScope.drawRimBead(
    bead: Float,
    reach: Float,
    rim: Float,
    look: LiveBead,
) {
    val dot = bead * PAUSE_DOT
    val voiced = (look.level / PAUSE_LEVEL).coerceIn(0f, 1f)
    val width = (dot + (bead - dot) * voiced) * look.widen
    val length = (width + (reach - width) * look.level).coerceAtLeast(width)
    drawRoundRect(
        color = look.color,
        topLeft = Offset(center.x - width / 2f, center.y - rim),
        size = Size(width, length),
        cornerRadius = CornerRadius(width / 2f),
    )
}

/** How many beads fit around a circle of radius [rim]. */
internal fun ringBeadCount(
    rim: Float,
    bead: Float,
): Int = beadCount((2 * PI * rim).toFloat(), bead)

private const val FULL_TURN = 360f
