@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Looks at frames in the middle of a change, where a layer the size of the content would cut its shadow off. */
@OptIn(ExperimentalTestApi::class)
class PresenceShadowTest {
    @Test
    fun `a shadow fades together with what casts it`() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            var shown by mutableStateOf(false)
            setContent {
                Ground { Presence(visible = shown, axis = PresenceAxis.None) { Floating() } }
            }
            change { shown = true }
            assertTrue(shadowShows(), "no shadow while fading in")

            settle()
            change { shown = false }
            assertTrue(shadowShows(), "no shadow while fading out")
        }

    @Test
    fun `a shadow stays while one thing replaces another`() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            var shown by mutableStateOf(1)
            setContent { Ground { ContentSwap(shown) { Floating() } } }
            change { shown = 2 }
            assertTrue(shadowShows(), "no shadow in the middle of a swap")
        }

    @Test
    fun `something that floats keeps its size while its room grows`() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            var shown by mutableStateOf(false)
            setContent {
                Ground {
                    Column {
                        Presence(visible = shown, clips = false) { Floating() }
                        Box(Modifier.size(80.dp, 20.dp).testTag("below"))
                    }
                }
            }
            change { shown = true }
            val room = onNodeWithTag("below").getUnclippedBoundsInRoot().top - 60.dp
            assertTrue(room > 0.dp && room < 40.dp, "the room is $room")
            assertEquals(40f, onNodeWithTag("floating").getBoundsInRoot().let { it.bottom - it.top }.value, 0.5f)
        }

    @Test
    fun `room for a shadow takes no room in the layout`() =
        runDesktopComposeUiTest(width = 200, height = 200) {
            setContent {
                Ground {
                    Column {
                        Presence(visible = true, axis = PresenceAxis.None) { Floating() }
                        ContentSwap(1, Modifier.testTag("swap")) { Box(Modifier.size(80.dp, 40.dp)) }
                        Presence(visible = false, axis = PresenceAxis.None) { Floating() }
                        Box(Modifier.size(80.dp, 20.dp).testTag("below"))
                    }
                }
            }
            assertEquals(100f, onNodeWithTag("swap").getUnclippedBoundsInRoot().top.value)
            assertEquals(140f, onNodeWithTag("below").getUnclippedBoundsInRoot().top.value)
            assertEquals(60f, onNodeWithTag("below").getUnclippedBoundsInRoot().left.value)
        }

    private fun DesktopComposeUiTest.change(by: () -> Unit) {
        waitForIdle()
        mainClock.autoAdvance = false
        by()
        repeat(5) { mainClock.advanceTimeByFrame() }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.settle() {
        mainClock.autoAdvance = true
        waitForIdle()
    }

    /** Whether anything is drawn 4 pixels outside the left edge. */
    private fun DesktopComposeUiTest.shadowShows(): Boolean = onRoot().captureToImage().toPixelMap()[55, 80].red < 0.98f

    @Composable
    private fun Ground(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Color.White).padding(60.dp)) { content() }

    @Composable
    private fun Floating() =
        Box(
            Modifier.size(80.dp, 40.dp).testTag("floating").drawBehind {
                val reach = 8.dp.toPx()
                val shadow = Size(size.width + 2 * reach, size.height + 2 * reach)
                drawRoundRect(Color.Black, Offset(-reach, -reach), shadow, CornerRadius(reach))
            },
        )
}
