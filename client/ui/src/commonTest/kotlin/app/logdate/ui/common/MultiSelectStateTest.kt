package app.logdate.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiSelectStateTest {
    @Test
    fun `holding an item that is already selected keeps it selected`() {
        val state = MultiSelectState()
        state.select("a")
        state.select("a")
        assertTrue(state.isSelected("a"))
        assertEquals(1, state.selectedIds.size)
    }

    @Test
    fun `selected items keep the order they were selected in`() {
        val state = MultiSelectState()
        listOf("c", "a", "b").forEach(state::toggle)
        state.toggle("a")
        state.select("a")
        assertEquals(listOf("c", "b", "a"), state.selectedIds.toList())
    }

    @Test
    fun `unselecting the last item ends the selection`() {
        val state = MultiSelectState()
        state.select("a")
        state.toggle("a")
        assertFalse(state.hasSelection)
    }
}
