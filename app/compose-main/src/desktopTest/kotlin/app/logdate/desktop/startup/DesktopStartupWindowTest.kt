package app.logdate.desktop.startup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopStartupWindowTest {
    @Test
    fun `the problem can be retried or left with the keyboard`() =
        runDesktopComposeUiTest(width = 560, height = 360) {
            val state = mutableStateOf<DesktopStartupState>(DesktopStartupState.Blocked(DesktopStartupProblem.KEY_UNAVAILABLE))
            var retries = 0
            var quits = 0
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    DesktopStartupContent(state.value, { retries++ }, { quits++ })
                }
            }

            onNodeWithText(RETRY).assertIsFocused().performKeyInput { pressKey(Key.Enter) }
            onRoot().performKeyInput { pressKey(Key.Tab) }
            onNodeWithText(QUIT).assertIsFocused().performKeyInput { pressKey(Key.Enter) }
            runOnIdle {
                assertEquals(1, retries)
                assertEquals(1, quits)
                state.value = DesktopStartupState.Blocked(DesktopStartupProblem.KEY_UNAVAILABLE, retrying = true)
            }

            onNodeWithText("couldn’t unlock your entries", substring = true).assertIsDisplayed()
            onNodeWithText("Trying again…").assertIsNotEnabled()
        }

    @Test
    fun `opening offers nothing to retry`() =
        runDesktopComposeUiTest(width = 560, height = 360) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    DesktopStartupContent(DesktopStartupState.Opening, {}, {})
                }
            }

            onNodeWithText("Opening your journal…").assertIsDisplayed()
            onNodeWithText(RETRY).assertDoesNotExist()
        }

    @Test
    fun `every problem can be read and acted on with large text in a narrow window`() {
        val titles =
            mapOf(
                DesktopStartupProblem.JOURNAL_UNREADABLE to "Couldn’t open your journal",
                DesktopStartupProblem.KEY_UNAVAILABLE to "Couldn’t open your journal",
                DesktopStartupProblem.ALREADY_OPEN to "LogDate is already open",
            )
        titles.forEach { (problem, title) ->
            runDesktopComposeUiTest(width = 400, height = 420) {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                        LogDateTheme(dynamicColor = false, darkTheme = true) {
                            DesktopStartupContent(DesktopStartupState.Blocked(problem), {}, {})
                        }
                    }
                }

                onNodeWithText(title).assertIsDisplayed()
                onNodeWithText(RETRY).performScrollTo().assertIsDisplayed()
                onNodeWithText(QUIT).performScrollTo().assertIsDisplayed()
            }
        }
    }

    private companion object {
        const val RETRY = "Try again"
        const val QUIT = "Quit LogDate"
    }
}
