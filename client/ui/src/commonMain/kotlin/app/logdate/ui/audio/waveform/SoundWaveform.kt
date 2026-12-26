@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.audio.waveform

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.media.audio.SoundSample
import app.logdate.ui.common.rememberControlledSliderState
import app.logdate.ui.media.playbackPosition
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp

/**
 * The colors of a [SoundWaveform].
 *
 * @param played beads that have been heard.
 * @param unplayed beads still to come.
 * @param playhead the bead being heard now, and the newest bead while recording.
 */
@Immutable
data class SoundWaveformColors(
    val played: Color,
    val unplayed: Color,
    val playhead: Color,
)

/** Theme colors and bead sizes for [SoundWaveform]. */
object SoundWaveformDefaults {
    /** Beads in a card, a list row or a small picture. */
    val BeadWidth: Dp = 5.dp

    /** Beads where the recording is the whole screen. */
    val LargeBeadWidth: Dp = 8.dp

    /** Colors for a waveform drawn on [ink]'s background, such as a tinted container. */
    @Composable
    fun colors(
        played: Color = MaterialTheme.colorScheme.primary,
        ink: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        playhead: Color = MaterialTheme.colorScheme.tertiary,
    ): SoundWaveformColors = SoundWaveformColors(played, ink.copy(alpha = UNPLAYED_ALPHA), playhead)

    private const val UNPLAYED_ALPHA = 0.38f
}

/**
 * A recording drawn as a row of rounded beads. A louder moment is taller, and a higher voice lifts the
 * bead above the middle while a lower one drops it below. Pauses are small dots.
 *
 * Every recording in LogDate is drawn with this, whatever its size. The number of beads follows the
 * width, so a bead is the same size on a watch-sized picture and on a tablet. While [isPlaying], the
 * beads around the current moment swell and take the playhead color. New amplitudes grow in from
 * where the beads are, so a waveform that is still being read never jumps.
 *
 * This only draws. Use [SoundScrubber] where people can move through the recording.
 *
 * @param amplitudes how loud and how high the recording is, oldest first. An empty list draws a row of dots.
 * @param progress how much has been heard, from 0 to 1.
 */
@Composable
fun SoundWaveform(
    amplitudes: List<SoundSample>,
    progress: Float,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    beadWidth: Dp = SoundWaveformDefaults.BeadWidth,
    colors: SoundWaveformColors = SoundWaveformDefaults.colors(),
) {
    var from by remember { mutableStateOf(amplitudes) }
    var to by remember { mutableStateOf(amplitudes) }
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(amplitudes) {
        if (amplitudes == to) return@LaunchedEffect
        from = blendAmplitudes(from, to, arrival.value)
        to = amplitudes
        arrival.snapTo(0f)
        arrival.animateTo(1f, spring(stiffness = Spring.StiffnessLow))
    }
    val swell by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "WaveformSwell",
    )
    val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

    Canvas(modifier) {
        val bead = beadWidth.toPx()
        val count = beadCount(size.width, bead)
        val old = beadLevels(from, count)
        val new = beadLevels(to, count)
        val oldLifts = beadLifts(from, count)
        val newLifts = beadLifts(to, count)
        val head = safeProgress * count - .5f
        repeat(count) { index ->
            val distance = index - head
            val near = exp(-distance * distance / 3f) * swell
            val heard = (.5f - distance).coerceIn(0f, 1f)
            drawBead(
                index = index,
                count = count,
                bead = bead,
                level = old[index] + (new[index] - old[index]) * arrival.value,
                lift = oldLifts[index] + (newLifts[index] - oldLifts[index]) * arrival.value,
                widen = 1f + .3f * near,
                grow = 1f + .3f * near,
                color = lerp(lerp(colors.unplayed, colors.played, heard), colors.playhead, near * heard),
            )
        }
    }
}

/**
 * A [SoundWaveform] that people drag, tap or step through to move to another moment.
 *
 * It is a Material slider underneath, so a keyboard, a switch and a screen reader can move it too,
 * and a screen reader hears a time rather than a fraction.
 *
 * @param onSeek receives the new position, from 0 to 1.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundScrubber(
    amplitudes: List<SoundSample>,
    progress: Float,
    durationMs: Long,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    beadWidth: Dp = SoundWaveformDefaults.BeadWidth,
    colors: SoundWaveformColors = SoundWaveformDefaults.colors(),
) {
    val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    Slider(
        state = rememberControlledSliderState(safeProgress),
        onValueChange = onSeek,
        enabled = durationMs > 0,
        modifier = modifier.playbackPosition(safeProgress, durationMs),
        // The swelling beads show the position, so there is no separate thumb.
        thumb = { Spacer(Modifier.size(0.dp)) },
        track = { SoundWaveform(amplitudes, it.value, Modifier.fillMaxSize(), isPlaying, beadWidth, colors) },
    )
}

/**
 * The waveform of a recording being made. New beads pop in at the end and push older ones along.
 *
 * Dots hold the space until there is enough sound to fill the row, so the row keeps its width from
 * the first moment. Beads settle and turn quiet while the recording is paused.
 *
 * @param levels how loud and how high the last moments were, newest last.
 */
@Composable
fun LiveSoundWaveform(
    levels: List<SoundSample>,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    beadWidth: Dp = SoundWaveformDefaults.BeadWidth,
    colors: SoundWaveformColors = SoundWaveformDefaults.colors(),
) {
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(levels, isRecording) {
        if (!isRecording || levels.isEmpty()) {
            arrival.animateTo(1f, tween(LEVEL_INTERVAL_MS))
        } else {
            arrival.snapTo(0f)
            arrival.animateTo(1f, tween(LEVEL_INTERVAL_MS, easing = LinearEasing))
        }
    }
    val settled by animateColorAsState(if (isRecording) colors.played else colors.unplayed, label = "WaveformPaused")
    val newestSwell by animateFloatAsState(if (isRecording) 1f else 0f, label = "WaveformNewestSwell")
    val newest by animateColorAsState(if (isRecording) colors.playhead else colors.unplayed, label = "WaveformNewest")

    Canvas(modifier) {
        val bead = beadWidth.toPx()
        val count = beadCount(size.width, bead)
        // One extra bead leaves at the start while the newest arrives at the end.
        val visible = levels.takeLast(count + 1)
        for (back in 0..count) {
            val sample = visible.getOrNull(visible.lastIndex - back) ?: Silence
            val hasSound = back < visible.size
            val age = back + arrival.value
            val pop = 1f - exp(-1.6f * age) * cos(2.2f * age)
            val edge = ((count - age) / (count * EDGE_FADE)).coerceIn(0f, 1f)
            val color = if (hasSound) lerp(newest, settled, (age / 4f).coerceIn(0f, 1f)) else colors.unplayed
            drawBead(
                index = count - 1 - back,
                count = count,
                bead = bead,
                level = beadLevel(sample.level) * pop,
                lift = sample.lift,
                // A new bead lands wide and settles as the next ones arrive.
                widen = 1f + .35f * exp(-.5f * age) * newestSwell,
                grow = 1f,
                color = color.copy(alpha = color.alpha * edge),
                shift = if (visible.isEmpty()) 0f else 1f - arrival.value,
            )
        }
    }
}

private fun DrawScope.drawBead(
    index: Int,
    count: Int,
    bead: Float,
    level: Float,
    lift: Float,
    widen: Float,
    grow: Float,
    color: Color,
    shift: Float = 0f,
) {
    val pitch = size.width / count
    val across = (index + shift + .5f) * pitch
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - across else across
    val dot = bead * PAUSE_DOT
    // A pause is a dot in the middle. As the level rises the dot widens into a bead, then the bead
    // grows taller and moves to the height of the voice.
    val voiced = (level / PAUSE_LEVEL).coerceIn(0f, 1f)
    val width = (dot + (bead - dot) * voiced) * widen
    val height = (width + (size.height * RESTING_HEIGHT - width) * level).times(grow).coerceIn(width.coerceAtMost(size.height), size.height)
    val top = ((size.height - height) / 2f - lift * voiced * size.height * LIFT_REACH).coerceIn(0f, size.height - height)
    drawRoundRect(
        color = color,
        topLeft = Offset(x - width / 2f, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(width / 2f),
    )
}

/** How many beads fit across [width], with a gap a little over half a bead between them. */
internal fun beadCount(
    width: Float,
    bead: Float,
): Int = if (bead <= 0f) 1 else (width / (bead * BEAD_PITCH)).toInt().coerceAtLeast(1)

/**
 * The height of each of [count] beads, from 0 for a pause to 1 for a shout.
 *
 * A bead covers an equal run of the recording and stands between its average and its loudest point,
 * so a long recording keeps the rhythm of its phrases. With fewer amplitudes than beads, the beads
 * in between slope from one to the next.
 */
internal fun beadLevels(
    amplitudes: List<SoundSample>,
    count: Int,
): FloatArray {
    val levels = FloatArray(count)
    if (amplitudes.isEmpty()) return levels
    for (index in 0 until count) {
        levels[index] =
            if (amplitudes.size < count) {
                val at = if (count == 1) 0f else index * (amplitudes.size - 1f) / (count - 1)
                val low = at.toInt()
                val high = (low + 1).coerceAtMost(amplitudes.lastIndex)
                val before = beadLevel(amplitudes[low].level)
                before + (beadLevel(amplitudes[high].level) - before) * (at - low)
            } else {
                val start = index * amplitudes.size / count
                val end = (index + 1) * amplitudes.size / count
                var loudest = 0f
                var sum = 0f
                for (sample in start until end) {
                    val level = beadLevel(amplitudes[sample].level)
                    loudest = maxOf(loudest, level)
                    sum += level
                }
                (loudest + sum / (end - start)) / 2f
            }
    }
    return levels
}

/**
 * How far each of [count] beads sits from the middle, from -1 for a low voice to 1 for a high one.
 *
 * A bead takes the average over its run of the recording, and louder moments count for more, so a
 * breath between words doesn't pull it back to the middle.
 */
internal fun beadLifts(
    amplitudes: List<SoundSample>,
    count: Int,
): FloatArray {
    val lifts = FloatArray(count)
    if (amplitudes.isEmpty()) return lifts
    for (index in 0 until count) {
        val start = index * amplitudes.size / count
        val end = ((index + 1) * amplitudes.size / count).coerceAtLeast(start + 1)
        var sum = 0f
        var weight = 0f
        for (sample in start until end) {
            val level = beadLevel(amplitudes[sample].level)
            sum += amplitudes[sample].lift * level
            weight += level
        }
        lifts[index] = if (weight > 0f) (sum / weight).coerceIn(-1f, 1f) else 0f
    }
    return lifts
}

/**
 * Spreads loudness over the height of a bead.
 *
 * Speech sits in a narrow band, so drawn as it is every bead comes out about the same height. This
 * curve keeps room noise low and lifts ordinary speech. It is the same for every recording, so beads
 * that are already drawn keep their height while the rest of the recording is read.
 */
internal fun beadLevel(amplitude: Float): Float {
    if (!amplitude.isFinite()) return 0f
    val level = abs(amplitude).coerceAtMost(1f)
    val squared = level * level
    return squared / (squared + SPEECH_LEVEL * SPEECH_LEVEL) * (1f + SPEECH_LEVEL * SPEECH_LEVEL)
}

/** The amplitudes part of the way from [from] to [to]. Lists of different lengths can't mix, so [to] wins past halfway. */
internal fun blendAmplitudes(
    from: List<SoundSample>,
    to: List<SoundSample>,
    fraction: Float,
): List<SoundSample> =
    when {
        fraction >= 1f -> to
        from.isEmpty() -> to.map { SoundSample(it.level * fraction, it.lift * fraction) }
        from.size != to.size -> if (fraction < .5f) from else to
        else -> from.zip(to) { old, new -> SoundSample(mix(old.level, new.level, fraction), mix(old.lift, new.lift, fraction)) }
    }

private fun mix(
    from: Float,
    to: Float,
    fraction: Float,
): Float = from + (to - from) * fraction

private val Silence = SoundSample(0f)
private const val BEAD_PITCH = 1.62f
private const val PAUSE_DOT = .6f
private const val PAUSE_LEVEL = .12f
private const val RESTING_HEIGHT = .66f
private const val LIFT_REACH = .17f
private const val SPEECH_LEVEL = .3f
private const val EDGE_FADE = .3f
private const val LEVEL_INTERVAL_MS = 100
