package app.logdate.feature.postcards

import androidx.compose.animation.core.spring
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import app.logdate.feature.postcards.ui.followWithSpring
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SpringFollowTest {
    private var goal by mutableStateOf(0f)
    private var place = 0f

    @Test
    fun `a goal that moves on the way bends the movement without a stop or a jump`() =
        runTest {
            val steps = follow(scale = 1f, goals = mapOf(0 to 100f, 6 to 200f), frames = 120)

            val speeds = steps.zipWithNext { a, b -> b - a }
            assertTrue(speeds.zipWithNext { a, b -> abs(b - a) }.max() < 12f, "It changes speed at once: $speeds")
            assertEquals(200f, steps.last())
        }

    @Test
    fun `with animations turned off it is there at once`() =
        runTest {
            val steps = follow(scale = 0f, goals = mapOf(0 to 100f), frames = 3)

            assertEquals(100f, steps.last())
        }

    private fun TestScope.follow(
        scale: Float,
        goals: Map<Int, Float>,
        frames: Int,
    ): List<Float> {
        val clock = BroadcastFrameClock()
        val motion =
            object : MotionDurationScale {
                override val scaleFactor = scale
            }
        val following =
            backgroundScope.launch(clock + motion) {
                followWithSpring(spring(1f, 700f), listOf(0.1f), { listOf(goal) }, { listOf(place) }) { place = it.single() }
            }
        val steps =
            List(frames) { frame ->
                goals[frame]?.let { goal = it }
                Snapshot.sendApplyNotifications()
                runCurrent()
                clock.sendFrame(frame * FRAME)
                runCurrent()
                place
            }
        following.cancel()
        return steps
    }

    private companion object {
        const val FRAME = 16_000_000L
    }
}
