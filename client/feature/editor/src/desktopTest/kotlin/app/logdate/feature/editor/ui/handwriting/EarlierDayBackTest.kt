package app.logdate.feature.editor.ui.handwriting

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EarlierDayBackTest {
    /** The Back to writing button's opacity follows this value, so stopping short leaves it faint. */
    @Test
    fun `browsing the earlier day finishes at full progress and returns to none`() =
        runDesktopComposeUiTest {
            val page = EntryPageOverviewState(initiallyExpanded = false)
            setContent { rememberEarlierDayTransition(page) }

            runOnIdle { page.earlierExpanded = true }
            waitForIdle()
            assertEquals(1f, page.browsingProgress)

            runOnIdle { page.earlierExpanded = false }
            waitForIdle()
            assertEquals(0f, page.browsingProgress)
        }
}
