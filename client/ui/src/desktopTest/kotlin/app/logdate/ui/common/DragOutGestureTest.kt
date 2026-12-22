package app.logdate.ui.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** Holding, tapping and dragging away share one thumbnail, so each has to leave the others alone. */
@OptIn(ExperimentalTestApi::class)
class DragOutGestureTest {
    private val events = mutableListOf<String>()

    private fun withTile(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 400, height = 400) {
            setContent {
                Box(
                    Modifier
                        .size(200.dp)
                        .testTag(TILE)
                        .combinedClickable(onLongClick = { events += "hold" }, onClick = { events += "tap" })
                        .pointerInput(Unit) { detectDragOut { events += "drag" } },
                )
            }
            test()
        }

    @Test
    fun `a tap only taps`() =
        withTile {
            onNodeWithTag(TILE).performTouchInput { click() }
            waitForIdle()
            assertEquals(listOf("tap"), events)
        }

    @Test
    fun `holding still does not start a drag`() =
        withTile {
            onNodeWithTag(TILE).performTouchInput { longClick() }
            waitForIdle()
            assertEquals(listOf("hold"), events)
        }

    @Test
    fun `holding and then moving drags out after the hold`() =
        withTile {
            onNodeWithTag(TILE).performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 50)
                moveBy(Offset(0f, 1f))
                moveBy(Offset(0f, viewConfiguration.touchSlop + 10f))
                up()
            }
            waitForIdle()
            assertEquals(listOf("hold", "drag"), events)
        }

    @Test
    fun `a finger that moves at once is scrolling and not dragging out`() =
        withTile {
            onNodeWithTag(TILE).performTouchInput {
                down(center)
                moveBy(Offset(0f, viewConfiguration.touchSlop + 10f))
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 50)
                moveBy(Offset(0f, 10f))
                up()
            }
            waitForIdle()
            assertEquals(emptyList(), events.filter { it == "drag" })
        }

    @Test
    fun `a mouse drags out without holding first`() =
        withTile {
            onNodeWithTag(TILE).performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(0f, viewConfiguration.touchSlop + 10f))
                release()
            }
            waitForIdle()
            assertEquals(1, events.count { it == "drag" })
        }

    private companion object {
        const val TILE = "tile"
    }
}
