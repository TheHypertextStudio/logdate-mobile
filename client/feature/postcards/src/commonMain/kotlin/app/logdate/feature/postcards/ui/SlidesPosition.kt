package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/**
 * Where slides are on screen, and how much else shows with them.
 *
 * @param gap how far apart the slides lie, in pixels. At 0 they are one canvas.
 * @param surroundings how much shows of the lines between slides and of what lies outside them, from 0 to 1. It is
 * there to work with, and not part of the finished images.
 * @param dim how dark the slides beside the one in view are, from 0 to 1
 */
data class ViewportPosition(
    val scale: Float,
    val offset: Offset,
    val gap: Float = 0f,
    val surroundings: Float = 1f,
    val dim: Float = 0f,
) {
    internal fun toList(): List<Float> = listOf(scale, offset.x, offset.y, gap, surroundings, dim)

    internal companion object {
        /** Closer than this can't be seen. */
        val precision = listOf(0.0002f, 0.1f, 0.1f, 0.1f, 0.002f, 0.002f)

        fun of(values: List<Float>) = ViewportPosition(values[0], Offset(values[1], values[2]), values[3], values[4], values[5])
    }
}

/**
 * The slides' own place on screen, which screens hand on to each other. The editor, the preview and the share screen
 * show the same slides, so going from one to another moves the slides instead of showing new ones.
 */
@Stable
class SlidesPosition {
    var current by mutableStateOf(ViewportPosition(1f, Offset.Zero))
        internal set

    /** False until the slides have been on any screen. The first one places them at once. */
    internal var isPlaced = false

    private var origin: Offset? = null

    /** Keeps the slides where they are in the window as a screen with its canvas at another [place] takes over. */
    internal fun moveOrigin(place: Offset) {
        origin?.takeIf { it != place }?.let { current = current.copy(offset = current.offset + it - place) }
        origin = place
    }

    internal fun moveBy(distance: Offset) {
        current = current.copy(offset = current.offset + distance)
    }

    /** Moves to wherever [target] says, and keeps following it. Stays put while there is none. */
    internal suspend fun follow(
        spec: FiniteAnimationSpec<Float>,
        target: () -> ViewportPosition?,
    ) = followWithSpring(
        spec = spec,
        precision = ViewportPosition.precision,
        target = { target()?.toList() },
        current = { current.toList() },
        onMove = { current = ViewportPosition.of(it) },
    )
}
