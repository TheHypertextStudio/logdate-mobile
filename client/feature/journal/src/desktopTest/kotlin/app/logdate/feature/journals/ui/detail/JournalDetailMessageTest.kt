package app.logdate.feature.journals.ui.detail

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class JournalDetailMessageTest {
    @Test
    fun aMessageStaysAboveTheNavigationButtons() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val messages = SnackbarHostState()
            setContent {
                LogDateTheme {
                    CompositionLocalProvider(LocalWorkspaceBottomInset provides 48.dp) {
                        JournalDetailScreenContent(JournalReadingActivityTest.state, onGoBack = {}, snackbarHostState = messages)
                    }
                    LaunchedEffect(Unit) { messages.showSnackbar("Journals merged") }
                }
            }
            assertTrue(onNodeWithText("Journals merged").getBoundsInRoot().bottom <= (891 - 48).dp)
        }
}
