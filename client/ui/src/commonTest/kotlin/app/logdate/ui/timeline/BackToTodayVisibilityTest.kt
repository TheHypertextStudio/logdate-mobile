package app.logdate.ui.timeline

import app.logdate.ui.timeline.newstuff.isStickyHeaderPinned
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

    @Test
    fun `hidden while phone chrome is hidden`() {
        assertFalse(isNewestDayScrolledAway(4, listOf("header-2026-12-17", "2026-12-17"), "2026-12-18", chromeHidden = true))
    }

    @Test
    fun `sticky header reports pinned only when anchored with content scrolling behind it`() {
        assertFalse(isStickyHeaderPinned(headerOffset = 0, headerSize = 48, contentOffset = 48))
        assertTrue(isStickyHeaderPinned(headerOffset = 0, headerSize = 48, contentOffset = 20))
        assertTrue(isStickyHeaderPinned(headerOffset = 0, headerSize = 48, contentOffset = null))
        assertFalse(isStickyHeaderPinned(headerOffset = 12, headerSize = 48, contentOffset = 60))
        assertFalse(isStickyHeaderPinned(headerOffset = null, headerSize = 48, contentOffset = null))
    }
}
