package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Moves some numbers towards a target that can change on any frame, such as while a keyboard slides up.
 *
 * An animation that starts over for every new target stops and jumps. This keeps its place and its speed, so
 * several changes in a row are one movement. It runs until it is cancelled, and rests while there is nothing to do.
 *
 * @param target where to go, or null to stay
 * @param current where the numbers are now, which something else can change as well, such as a finger
 * @param precision how close is close enough, for each number
 */
internal suspend fun followWithSpring(
    spec: FiniteAnimationSpec<Float>,
    precision: List<Float>,
    target: () -> List<Float>?,
    current: () -> List<Float>,
    onMove: (List<Float>) -> Unit,
) {
    val shape = spec as? SpringSpec<Float>
    val spring = FloatSpringSpec(shape?.dampingRatio ?: Spring.DampingRatioNoBouncy, shape?.stiffness ?: Spring.StiffnessMedium)
    // Android turns every animation off this way when someone asks for less motion.
    val isStill = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
    while (true) {
        snapshotFlow(target).first { it != null && it != current() }
        var speeds = List(precision.size) { 0f }
        var before = withFrameNanos { it }
        var isMoving = true
        while (isMoving) {
            withFrameNanos { now ->
                val goal = target()
                val from = current()
                if (goal == null || goal == from) {
                    isMoving = false
                    return@withFrameNanos
                }
                val time = now - before
                before = now
                if (isStill) {
                    onMove(goal)
                    return@withFrameNanos
                }
                val next = goal.indices.map { spring.getValueFromNanos(time, from[it], goal[it], speeds[it]) }
                speeds = goal.indices.map { spring.getVelocityFromNanos(time, from[it], goal[it], speeds[it]) }
                val isThere =
                    goal.indices.all { abs(next[it] - goal[it]) < precision[it] && abs(speeds[it]) < precision[it] * RESTING_SPEED }
                onMove(if (isThere) goal else next)
            }
        }
    }
}

/** Per second and unit of precision: slower than this doesn't show from one frame to the next. */
private const val RESTING_SPEED = 30f
