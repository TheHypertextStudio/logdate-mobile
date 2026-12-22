package app.logdate.ui.workspace

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** A destination's own action sits in the header, where phones have room for one main action. */
@OptIn(ExperimentalTestApi::class)
class WorkspaceDestinationActionTest {
    private val destinations =
        listOf(
            WorkspaceDestination("day", "Timeline", Icons.Default.Place),
            WorkspaceDestination("library", "Library", Icons.Default.Place),
        )
    private var selected by mutableStateOf("library")
    private var added = 0

    @Test fun onAPhoneItTakesTheCreateButtonsPlace() =
        workspace(width = 411, height = 900) {
            onNodeWithContentDescription("Add photos").assertIsDisplayed().performClick()
            assertEquals(1, added)
            onNodeWithContentDescription("New entry").assertDoesNotExist()

            selected = "day"
            waitForIdle()
            onNodeWithContentDescription("New entry").assertIsDisplayed()
            onNodeWithContentDescription("Add photos").assertDoesNotExist()
        }

    @Test fun besideARailBothAreThere() =
        workspace(width = 1280, height = 800) {
            onNodeWithContentDescription("Add photos").assertIsDisplayed()
            onNodeWithContentDescription("New entry").assertIsDisplayed()
        }

    private fun workspace(
        width: Int,
        height: Int,
        test: ComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            LogDateTheme {
                WorkspaceScaffold(
                    destinations,
                    selected,
                    {},
                    onCreate = {},
                    createLabel = "New entry",
                    destinationAction =
                        WorkspaceDestinationAction("Add photos", PlatformIcons.add()) { added++ }.takeIf { selected == "library" },
                ) { Text("Content") }
            }
        }
        waitForIdle()
        test()
    }
}
