package app.logdate.feature.rewind.ui.detail

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RewindStackGestureStateTest {
    @Test
    fun `threshold uses actual front card distance in either direction`() {
        for (direction in listOf(-1f, 1f)) {
            val state = RewindStackGestureState()
            state.drag(id = "front", translation = Offset(200f * direction, 10f))
            assertEquals(1f, state.progress(cardWidth = 760f, isFront = true))
            assertTrue(state.finish(id = "front", predicted = Offset.Zero, cardWidth = 760f, isFront = true, reducedMotion = false))
            assertEquals(direction, state.departureDirection)
            assertNull(state.draggingId)
        }
    }

    @Test
    fun `placement and momentum stay on the grabbed card`() {
        val state = RewindStackGestureState()
        state.drag(id = "front", translation = Offset(50f, 20f))
        state.drag(id = "rear", translation = Offset(300f, 50f))
        assertEquals(Offset.Zero, state.offset("rear"))
        assertFalse(state.finish(id = "front", predicted = Offset(10000f, 5000f), cardWidth = 760f, isFront = true, reducedMotion = false))
        assertEquals(Offset(98f, 68f), state.offset("front"))
        state.drag(id = "front", translation = Offset(10f, 0f))
        assertEquals(Offset(108f, 68f), state.offset("front"))
        state.reset()
        assertNull(state.draggingId)
        assertEquals(Offset.Zero, state.offset("front"))
    }

    @Test
    fun `repeated nudges dismiss at the actual distance from rest`() {
        val state = RewindStackGestureState()
        state.drag(id = "front", translation = Offset(80f, 0f))
        assertFalse(state.finish(id = "front", predicted = Offset.Zero, cardWidth = 600f, isFront = true, reducedMotion = true))
        state.drag(id = "front", translation = Offset(80f, 0f))
        assertEquals(1f, state.progress(cardWidth = 600f, isFront = true))
        assertTrue(state.finish(id = "front", predicted = Offset.Zero, cardWidth = 600f, isFront = true, reducedMotion = true))
    }

    @Test
    fun `promotion centers the new front and cancels the old drag`() {
        val state = RewindStackGestureState()
        state.drag(id = "rear", translation = Offset(70f, 30f))
        state.finish(id = "rear", predicted = Offset.Zero, cardWidth = 600f, isFront = false, reducedMotion = true)
        state.drag(id = "front", translation = Offset(90f, 10f))
        state.activate("rear")
        assertNull(state.draggingId)
        assertEquals(Offset.Zero, state.offset("rear"))
        assertEquals(Offset(90f, 10f), state.offset("front"))
        assertFalse(state.finish(id = "front", predicted = Offset.Zero, cardWidth = 600f, isFront = true, reducedMotion = false))
    }

    @Test
    fun `rear and vertical drags stay placed and reduced motion has no coast`() {
        for (isFront in listOf(false, true)) {
            val state = RewindStackGestureState()
            val delta = Offset(200f, if (isFront) 250f else 0f)
            state.drag(id = "card", translation = delta)
            assertEquals(0f, state.progress(cardWidth = 760f, isFront = isFront))
            assertFalse(
                state.finish(
                    id = "card",
                    predicted = Offset(500f, 400f),
                    cardWidth = 760f,
                    isFront = isFront,
                    reducedMotion = true,
                ),
            )
            assertEquals(delta, state.offset("card"))
        }
    }
}
