package app.logdate.ui.workspace

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.LocalScreenReaderOverride
import app.logdate.ui.theme.LogDateTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Home's content grows into the room its bars leave, frame by frame, instead of jumping into it. */
@OptIn(ExperimentalTestApi::class)
class WorkspaceChromeFramesTest {
    private val destinations =
        listOf(
            WorkspaceDestination("day", "Locations", Icons.Default.Place),
            WorkspaceDestination("places", "Journals", Icons.Default.Place),
        )

    @Test fun scrollingInHidesTheNavigationBarWithoutAJump() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            showHome(rows = 60)
            val before = contentBottom()
            mainClock.autoAdvance = false
            val bottoms = bottomsWhileDragging(by = -200f)

            assertEquals(800f, bottoms.last())
            assertGradual(listOf(before) + bottoms)
            onNodeWithText("Journals").assertDoesNotExist()
        }

    @Test fun scrollingBackBringsTheNavigationBarBackWithoutAJump() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            showHome(rows = 60)
            val withBar = contentBottom()
            drag(by = -300f)
            waitForIdle()
            val before = contentBottom()
            mainClock.autoAdvance = false
            val bottoms = bottomsWhileDragging(by = 100f)

            assertEquals(withBar, bottoms.last())
            assertGradual(listOf(before) + bottoms)
            onNodeWithText("Journals").assertIsDisplayed()
        }

    @Test fun contentThatFitsOnceTheBarsLeaveStillBringsThemBack() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            // Taller than the room beside the bars by just enough to hide them, shorter than the window.
            showHome(rows = 15)
            drag(by = -300f)
            waitForIdle()
            drag(by = 100f)
            waitForIdle()
            onNodeWithText("Journals").assertIsDisplayed()
        }

    @Test fun aListThatSnapsForwardAfterAScrollBackKeepsTheNavigationBar() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            setContent {
                LogDateTheme {
                    WorkspaceScaffold(destinations, "day", {}) {
                        val state = rememberLazyListState()
                        LazyColumn(
                            Modifier.fillMaxSize().testTag("list"),
                            state = state,
                            flingBehavior = rememberSnapFlingBehavior(state),
                        ) {
                            items(6) { Text("Card $it", Modifier.height(700.dp)) }
                        }
                    }
                }
            }
            drag(by = -600f)
            waitForIdle()
            onNodeWithText("Journals").assertDoesNotExist()
            drag(by = 150f, hold = true)
            waitForIdle()
            onNodeWithText("Journals").assertIsDisplayed()
        }

    @Test fun aScreenReaderKeepsTheNavigationBar() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            showHome(rows = 60, screenReader = true)
            drag(by = -300f)
            waitForIdle()
            onNodeWithText("Journals").assertIsDisplayed()
        }

    @Test fun chromeHiddenLocalTracksScrollState() =
        runDesktopComposeUiTest(width = 400, height = 800) {
            var observedChromeHidden = true
            setContent {
                LogDateTheme {
                    WorkspaceScaffold(destinations, "day", {}) {
                        val hidden = LocalWorkspaceChromeHidden.current
                        SideEffect { observedChromeHidden = hidden }
                        LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                            items(60) { Text("Row $it", Modifier.height(48.dp)) }
                        }
                    }
                }
            }
            waitForIdle()
            assertEquals(false, observedChromeHidden)
            drag(by = -300f)
            waitForIdle()
            assertEquals(true, observedChromeHidden)
            drag(by = 150f, hold = true)
            waitForIdle()
            assertEquals(false, observedChromeHidden)
        }

    private fun ComposeUiTest.showHome(
        rows: Int,
        screenReader: Boolean = false,
    ) = setContent {
        LogDateTheme {
            CompositionLocalProvider(LocalScreenReaderOverride provides screenReader) {
                WorkspaceScaffold(destinations, "day", {}) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        items(rows) { Text("Row $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.contentBottom(): Float = onNodeWithTag("list").getBoundsInRoot().bottom.value

    /** Drags the list; [hold] stops before letting go, so nothing is flung. */
    private fun ComposeUiTest.drag(
        by: Float,
        hold: Boolean = false,
    ) = onNodeWithTag("list").performTouchInput {
        down(center)
        repeat(DRAG_STEPS) { moveBy(Offset(0f, by / DRAG_STEPS)) }
        if (hold) moveBy(Offset.Zero, delayMillis = 200)
        up()
    }

    /** Where the content ends on every frame of a drag and of what follows it. */
    private fun ComposeUiTest.bottomsWhileDragging(by: Float): List<Float> {
        val bottoms = mutableListOf<Float>()
        onNodeWithTag("list").performTouchInput { down(center) }
        repeat(DRAG_STEPS) {
            onNodeWithTag("list").performTouchInput { moveBy(Offset(0f, by / DRAG_STEPS)) }
            bottoms += contentBottom()
        }
        repeat(40) {
            mainClock.advanceTimeByFrame()
            bottoms += contentBottom()
        }
        return bottoms
    }

    private fun assertGradual(positions: List<Float>) {
        val total = abs(positions.last() - positions.first())
        val largest = positions.zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue(total > 0f, "Nothing moved")
        assertTrue(largest < total * 0.4f, "One frame moved $largest of $total: $positions")
    }

    private companion object {
        const val DRAG_STEPS = 10
    }
}
