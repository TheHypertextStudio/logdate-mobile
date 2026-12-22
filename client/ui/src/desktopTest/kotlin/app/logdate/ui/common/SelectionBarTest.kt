package app.logdate.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SelectionBarTest {
    private val labels = listOf("Share", "Write about", "Add to journal", "Postcard", "Carousel")

    @Composable
    private fun actions(
        count: Int,
        onClick: (String) -> Unit = {},
    ) = labels.take(count).map { label -> SelectionAction(label, PlatformIcons.share()) { onClick(label) } }

    @Test
    fun `a phone stacks the actions under the count and shows them all`() =
        runDesktopComposeUiTest(width = 360, height = 800) {
            setContent { LogDateTheme { SelectionBar(3, actions(5), onClear = {}) } }
            val count = onNodeWithText("3 selected").assertIsDisplayed().getBoundsInRoot()
            labels.forEach { label -> assertTrue(label(label).top >= count.bottom, "$label is beside the count") }
            assertInside(360)
        }

    @Test
    fun `a wide screen keeps the actions beside the count`() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { LogDateTheme { SelectionBar(3, actions(3), onClear = {}) } }
            val count = onNodeWithText("3 selected").getBoundsInRoot()
            labels.take(3).forEach { label -> assertTrue(label(label).left >= count.right, "$label is under the count") }
            val bar = onNodeWithTag(SELECTION_BAR_TAG).getBoundsInRoot()
            assertTrue(bar.right - bar.left < 700.dp, "The bar stretches across the screen")
        }

    @Test
    fun `large text still shows every action on a phone`() =
        runDesktopComposeUiTest(width = 360, height = 800) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    LogDateTheme { SelectionBar(3, actions(3), onClear = {}) }
                }
            }
            labels.take(3).forEach { onNodeWithText(it).assertIsDisplayed() }
            assertInside(360)
        }

    @Test
    fun `progress replaces the count and holds the actions`() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            setContent { LogDateTheme { SelectionBar(3, actions(1), onClear = {}, progress = "Saving 3 items") } }
            onNodeWithText("Saving 3 items").assertIsDisplayed()
            onNodeWithText("3 selected").assertDoesNotExist()
            onNodeWithText("Share").assertIsNotEnabled()
        }

    @Test
    fun `a problem leaves the actions ready to try again`() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            val clicked = mutableListOf<String>()
            setContent { LogDateTheme { SelectionBar(3, actions(1, clicked::add), onClear = {}, problem = "Tap Share again.") } }
            onNodeWithText("Tap Share again.").assertIsDisplayed()
            onNodeWithText("Share").assertIsEnabled().performClick()
            assertEquals(listOf("Share"), clicked)
        }

    @Test
    fun `the close button clears the selection`() =
        runDesktopComposeUiTest(width = 411, height = 800) {
            var cleared = 0
            setContent { LogDateTheme { SelectionBar(3, actions(1), onClear = { cleared++ }) } }
            onNodeWithContentDescription("Clear selection").performClick()
            assertEquals(1, cleared)
        }

    private fun ComposeUiTest.label(text: String) = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()

    private fun ComposeUiTest.assertInside(width: Int) {
        val bar = onNodeWithTag(SELECTION_BAR_TAG).getBoundsInRoot()
        assertTrue(bar.left >= 0.dp && bar.right <= width.dp, "The bar leaves the screen: $bar")
    }
}
