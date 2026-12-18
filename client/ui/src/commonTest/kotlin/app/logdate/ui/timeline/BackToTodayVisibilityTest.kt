package app.logdate.ui.timeline

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackToTodayVisibilityTest {
    @Test
    fun `hidden at the top of the timeline`() {
        assertFalse(isNewestDayScrolledAway(0, listOf("suggestion", "header-2026-12-18", "2026-12-18"), "2026-12-18"))
    }

    @Test
    fun `hidden while the entries of today are still on screen under its pinned header`() {
        assertFalse(isNewestDayScrolledAway(1, listOf("header-2026-12-18", "2026-12-18", "header-2026-12-17"), "2026-12-18"))
    }

    @Test
    fun `shown once today has scrolled away`() {
        assertTrue(isNewestDayScrolledAway(4, listOf("header-2026-12-17", "2026-12-17"), "2026-12-18"))
    }
}
