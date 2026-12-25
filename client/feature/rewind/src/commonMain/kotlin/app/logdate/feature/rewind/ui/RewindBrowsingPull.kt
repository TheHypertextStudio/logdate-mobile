package app.logdate.feature.rewind.ui

import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * Turns a drag past the end of a list into a switch between covers and grid.
 *
 * Only movement the list itself can't use counts, and nothing happens until a drag of [threshold] is released.
 * [direction] is 1 for pulling down past the top and -1 for pulling up past the bottom.
 */
internal class RewindBrowsingPull(
    private val threshold: Float,
    private val direction: Float,
    private val reduceMotion: () -> Boolean,
    private val onSwitch: () -> Unit,
) : NestedScrollConnection {
    private var distance by mutableFloatStateOf(0f)
    private var gesture = 0

    /** How close the pull is to switching, from 0 to 1. */
    val progress: Float get() = (distance / threshold).coerceIn(0f, 1f)

    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (distance > 0f && available.y * direction < 0f) drag(available, source) else Offset.Zero

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (available.y * direction > 0f) drag(available, source) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (distance == 0f) return Velocity.Zero
        val release = ++gesture
        when {
            progress >= 1f -> {
                // Stays pulled, so the covers leave from the size they are drawn at.
                onSwitch()
            }

            reduceMotion() -> {
                distance = 0f
            }

            else -> {
                animate(initialValue = distance, targetValue = 0f) { value, _ -> if (release == gesture) distance = value }
            }
        }
        return available
    }

    /** Forgets the last pull, once the view it belongs to is back. */
    fun reset() {
        gesture++
        distance = 0f
    }

    private fun drag(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        gesture++
        val before = distance
        distance = (before + available.y * direction * RESISTANCE).coerceIn(0f, threshold)
        return Offset(0f, (distance - before) / RESISTANCE * direction)
    }

    private companion object {
        const val RESISTANCE = 0.6f
    }
}
