package app.logdate.ui.workspace

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkspaceChromeScrollTest {
    @Test
    fun scrollingIntoTheContentHidesTheChromeAfterTheThreshold() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -20f, available = 0f)
        assertFalse(chrome.hidden)
        chrome.onScrolled(consumed = -25f, available = 0f)
        assertTrue(chrome.hidden)
    }

    @Test
    fun scrollingBackBringsTheChromeBack() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -60f, available = 0f)
        assertTrue(chrome.hidden)
        chrome.onScrolled(consumed = 30f, available = 0f)
        assertTrue(chrome.hidden)
        chrome.onScrolled(consumed = 15f, available = 0f)
        assertFalse(chrome.hidden)
    }

    @Test
    fun reachingTheTopAlwaysShowsTheChrome() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -60f, available = 0f)
        chrome.onScrolled(consumed = 0f, available = 5f)
        assertFalse(chrome.hidden)
    }

    @Test
    fun smallBackAndForthMovementDoesNotHideTheChrome() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        repeat(5) {
            chrome.onScrolled(consumed = -30f, available = 0f)
            chrome.onScrolled(consumed = 30f, available = 0f)
        }
        assertFalse(chrome.hidden)
    }

    @Test
    fun settlingTheOtherWayAfterADragLeavesTheChromeAsItWas() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -60f, available = 0f)
        chrome.onScrolled(consumed = 60f, available = 0f)
        chrome.onScrolled(consumed = -60f, available = 0f, dragged = false)
        assertFalse(chrome.hidden)
    }

    @Test
    fun aFlickThatCarriesOnHidesTheChrome() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -10f, available = 0f)
        chrome.onScrolled(consumed = -60f, available = 0f, dragged = false)
        assertTrue(chrome.hidden)
    }

    @Test
    fun turningItOffKeepsTheChromeOnScreen() {
        val chrome = WorkspaceChromeScroll(threshold = 40f)
        chrome.onScrolled(consumed = -60f, available = 0f)
        chrome.enabled = false
        assertFalse(chrome.hidden)
    }
}
