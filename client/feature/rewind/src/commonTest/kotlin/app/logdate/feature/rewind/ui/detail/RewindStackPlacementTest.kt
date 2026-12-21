package app.logdate.feature.rewind.ui.detail

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RewindStackPlacementTest {
    @Test
    fun `rear cards reveal both sides and the front stays anchored`() {
        val front = Size(760f, 590f)
        val rear = Size(600f, 240f)
        for (id in listOf("m1", "m2", "m3", "m4", "q1", "q2")) {
            val first = RewindStackPlacement.offset(frontId = id, depth = 1, front = front, card = rear, scale = 0.96f)
            val second = RewindStackPlacement.offset(frontId = id, depth = 2, front = front, card = rear, scale = 0.93f)
            assertTrue(first.x * second.x < 0f)
            assertTrue(first.y * second.y < 0f)
            assertTrue(abs(first.x) + rear.width * 0.96f / 2f > front.width / 2f)
            assertTrue(abs(second.x) + rear.width * 0.93f / 2f > front.width / 2f)
            assertEquals(Offset.Zero, RewindStackPlacement.offset(frontId = id, depth = 0, front = front, card = front, scale = 1f))
        }
    }

    @Test
    fun `arrangements vary across memories and stay stable across reads`() {
        val size = Size(600f, 300f)
        val positions =
            (0 until 20).map {
                RewindStackPlacement.offset(frontId = "memory-$it", depth = 1, front = size, card = size, scale = 0.96f)
            }
        assertTrue(positions.any { it.x < 0f } && positions.any { it.x > 0f })
        assertTrue(positions.any { it.y < 0f } && positions.any { it.y > 0f })
        assertEquals(
            positions[3],
            RewindStackPlacement.offset(frontId = "memory-3", depth = 1, front = size, card = size, scale = 0.96f),
        )
    }

    @Test
    fun `scales match depth tiers`() {
        assertEquals(1.0f, RewindStackPlacement.scale(0))
        assertEquals(0.96f, RewindStackPlacement.scale(1))
        assertEquals(0.93f, RewindStackPlacement.scale(2))
    }
}
