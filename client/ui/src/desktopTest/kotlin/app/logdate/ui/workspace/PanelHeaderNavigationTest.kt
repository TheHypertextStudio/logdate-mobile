package app.logdate.ui.workspace

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/** The button that leaves a panel comes before its title, wherever the header has room for it. */
@OptIn(ExperimentalTestApi::class)
class PanelHeaderNavigationTest {
    private data class Header(
        val back: DpRect,
        val title: DpRect,
        val action: DpRect,
    )

    private fun header(
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ): Header {
        lateinit var header: Header
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = 1f, fontScale = fontScale),
                    LocalLayoutDirection provides direction,
                ) {
                    PanelHeader(
                        title = "February 20",
                        modifier = Modifier.size(width = 400.dp, height = 300.dp),
                        navigation = { TextButton(onClick = {}) { Text("Back") } },
                        actions = { TextButton(onClick = {}) { Text("Edit") } },
                    )
                }
            }
            header =
                Header(
                    back = onNodeWithText("Back").getBoundsInRoot(),
                    title = onNodeWithText("February 20").getBoundsInRoot(),
                    action = onNodeWithText("Edit").getBoundsInRoot(),
                )
        }
        return header
    }

    @Test
    fun `the back button leads the title and actions follow it`() {
        val (back, title, action) = header()
        assertTrue(back.right <= title.left, "back $back, title $title")
        assertTrue(title.right <= action.left, "title $title, action $action")
    }

    @Test
    fun `right to left mirrors the header`() {
        val (back, title, action) = header(direction = LayoutDirection.Rtl)
        assertTrue(back.left >= title.right, "back $back, title $title")
        assertTrue(title.left >= action.right, "title $title, action $action")
    }

    @Test
    fun `large text puts the buttons above the title at opposite ends`() {
        val (back, title, action) = header(fontScale = 2f)
        assertTrue(back.bottom <= title.top, "back $back, title $title")
        assertTrue(action.bottom <= title.top, "action $action, title $title")
        assertTrue(back.right <= action.left, "back $back, action $action")
    }
}
