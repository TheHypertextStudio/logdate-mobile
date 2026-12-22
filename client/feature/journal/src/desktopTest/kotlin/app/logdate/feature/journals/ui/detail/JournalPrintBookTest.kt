package app.logdate.feature.journals.ui.detail

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class JournalPrintBookTest {
    private val lake = JournalDetailUiState.Success(Uuid.random(), "Lake house", emptyList())

    @Test
    fun aJournalCanBePrintedAsABook() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var printed: Uuid? = null
            setContent { LogDateTheme { JournalDetailScreenContent(lake, onGoBack = {}, onPrintBook = { printed = it }) } }

            onNodeWithContentDescription("Journal options").performClick()
            onNodeWithText("Print book").performClick()

            assertEquals(lake.journalId, printed)
        }

    @Test
    fun printingIsNotOfferedWhileItIsOff() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent { LogDateTheme { JournalDetailScreenContent(lake, onGoBack = {}) } }

            onNodeWithContentDescription("Journal options").performClick()

            onNodeWithText("Print book").assertDoesNotExist()
        }
}
