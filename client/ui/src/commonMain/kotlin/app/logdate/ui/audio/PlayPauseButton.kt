@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.audio

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.playback_pause
import logdate.client.ui.generated.resources.playback_play
import org.jetbrains.compose.resources.stringResource

/** The sizes of [PlayPauseButton]. The smallest is still a full 48dp touch area. */
enum class PlayPauseButtonSize(
    internal val container: Dp,
    internal val icon: Dp,
) {
    /** In a card or list row. */
    Small(48.dp, 24.dp),

    /** Beside a waveform that is the main thing on a panel. */
    Medium(56.dp, 28.dp),

    /** On a screen that is only the recording. */
    Large(80.dp, 40.dp),
}

/**
 * The one button that starts and pauses a recording.
 *
 * It is round while paused and becomes a rounded square while playing, the play triangle splits into
 * the pause bars, and its corners tighten under a finger. Pass [colors] when it sits on a tinted
 * container; the icon always follows them.
 */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: PlayPauseButtonSize = PlayPauseButtonSize.Medium,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateFloatAsState(
        targetValue =
            if (pressed) {
                PRESSED_CORNER
            } else if (isPlaying) {
                PLAYING_CORNER
            } else {
                PAUSED_CORNER
            },
        animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
        label = "PlayPauseCorner",
    )
    val description = stringResource(if (isPlaying) Res.string.playback_pause else Res.string.playback_play)
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(size.container).semantics { contentDescription = description },
        enabled = enabled,
        shape = RoundedCornerShape(percent = corner.toInt()),
        colors = colors,
        interactionSource = interactionSource,
    ) {
        PlayPauseIcon(isPlaying, Modifier.size(size.icon))
    }
}

/** The play triangle that splits into two pause bars, in the current content color. */
@Composable
private fun PlayPauseIcon(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = LocalContentColor.current
    val pause by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
        label = "PlayPauseMorph",
    )
    Canvas(modifier) {
        val path = playPausePath(pause)
        // The outline rounds the corners of the straight-edged shapes.
        drawPath(path, tint, style = Fill)
        drawPath(path, tint, style = Stroke(size.minDimension * CORNER_STROKE, join = StrokeJoin.Round))
    }
}

/** The triangle is two halves that meet in the middle. Each half becomes one bar as [pause] goes from 0 to 1. */
private fun DrawScope.playPausePath(pause: Float): Path {
    fun at(
        play: Offset,
        paused: Offset,
    ) = Offset(
        (play.x + (paused.x - play.x) * pause) * size.width,
        (play.y + (paused.y - play.y) * pause) * size.height,
    )
    return Path().apply {
        fillType = PathFillType.NonZero
        listOf(
            listOf(
                at(Offset(.32f, .24f), Offset(.29f, .25f)),
                at(Offset(.54f, .37f), Offset(.39f, .25f)),
                at(Offset(.54f, .63f), Offset(.39f, .75f)),
                at(Offset(.32f, .76f), Offset(.29f, .75f)),
            ),
            listOf(
                at(Offset(.54f, .37f), Offset(.61f, .25f)),
                at(Offset(.76f, .5f), Offset(.71f, .25f)),
                at(Offset(.76f, .5f), Offset(.71f, .75f)),
                at(Offset(.54f, .63f), Offset(.61f, .75f)),
            ),
        ).forEach { half ->
            moveTo(half.first().x, half.first().y)
            half.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
    }
}

private const val PAUSED_CORNER = 50f
private const val PLAYING_CORNER = 30f
private const val PRESSED_CORNER = 22f
private const val CORNER_STROKE = .11f
