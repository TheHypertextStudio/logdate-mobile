package app.logdate.feature.journals.ui.creation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class JournalCreationScreenTest {
    /** The height a phone has left over its keyboard. */
    @Test
    fun `Finish stays reachable when the fields don't fit`() =
        runDesktopComposeUiTest(width = 411, height = 420) {
            val created = mutableListOf<NewJournalRequest>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    JournalCreationScreenContent(onGoBack = {}, onNewJournal = { created += it }, initialTitle = "Summer in Lisbon")
                }
            }

            onNodeWithText("Finish").assertIsDisplayed()
            onNodeWithContentDescription("What is this for?").performScrollTo().assertIsDisplayed()
            onNodeWithText("Finish").assertIsDisplayed().performClick()
            assertEquals("Summer in Lisbon", created.single().title)
        }
}
