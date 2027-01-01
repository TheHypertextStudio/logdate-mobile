package app.logdate.ui.audio.waveform

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.logdate.client.media.audio.SoundSample
import kotlin.math.cos
import kotlin.math.exp

/**
 * One bead of a recording being made, in the frame being drawn.
 *
 * @param age how many beads have started to arrive since this one did, so it grows smoothly as it moves along.
 * @param widen how much wider than usual it is.
 */
internal class LiveBead(
    val level: Float,
    val lift: Float,
    val age: Float,
    val widen: Float,
    val color: Color,
)

/** How the beads of a recording being made move, whether they sit in a row or around a ring. */
internal class LiveBeadMotion(
    private val arrival: Animatable<Float, *>,
    private val settled: State<Color>,
    private val newest: State<Color>,
    private val newestSwell: State<Float>,
) {
    /** The bead [back] places behind the newest, out of [count]. [visible] is the sound they show, newest last. */
    fun look(
        back: Int,
        count: Int,
        visible: List<SoundSample>,
        colors: SoundWaveformColors,
    ): LiveBead {
        val sample = visible.getOrNull(visible.lastIndex - back)
        val age = back + arrival.value
        val pop = 1f - exp(-1.6f * age) * cos(2.2f * age)
        val edge = ((count - age) / (count * EDGE_FADE)).coerceIn(0f, 1f)
        val color = if (sample == null) colors.unplayed else lerp(newest.value, settled.value, (age / 4f).coerceIn(0f, 1f))
        return LiveBead(
            level = beadLevel(sample?.level ?: 0f) * pop,
            lift = sample?.lift ?: 0f,
            age = age,
            // A new bead lands wide and settles as the next ones arrive.
            widen = 1f + .35f * exp(-.5f * age) * newestSwell.value,
            color = color.copy(alpha = color.alpha * edge),
        )
    }
}

/** Moves the beads along once for each new sample in [levels], and settles them while the recording is paused. */
@Composable
internal fun rememberLiveBeadMotion(
    levels: List<SoundSample>,
    isRecording: Boolean,
    colors: SoundWaveformColors,
): LiveBeadMotion {
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(levels, isRecording) {
        if (!isRecording || levels.isEmpty()) {
            arrival.animateTo(1f, tween(LEVEL_INTERVAL_MS))
        } else {
            arrival.snapTo(0f)
            arrival.animateTo(1f, tween(LEVEL_INTERVAL_MS, easing = LinearEasing))
        }
    }
    val settled = animateColorAsState(if (isRecording) colors.played else colors.unplayed, label = "WaveformPaused")
    val newestSwell = animateFloatAsState(if (isRecording) 1f else 0f, label = "WaveformNewestSwell")
    val newest = animateColorAsState(if (isRecording) colors.playhead else colors.unplayed, label = "WaveformNewest")
    return remember(arrival, settled, newest, newestSwell) { LiveBeadMotion(arrival, settled, newest, newestSwell) }
}

private const val EDGE_FADE = .3f
private const val LEVEL_INTERVAL_MS = 100
