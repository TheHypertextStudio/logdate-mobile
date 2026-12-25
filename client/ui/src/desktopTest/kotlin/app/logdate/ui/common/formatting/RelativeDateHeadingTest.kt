package app.logdate.ui.common.formatting

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RelativeDateHeadingTest {
    private val wednesday = LocalDate(2026, 10, 28)
    private val saturday = LocalDate(2026, 10, 24)

    @Test
    fun `a heading starts with a capital and the same date inside a sentence does not`() =
        runDesktopComposeUiTest {
            var heading = ""
            var inSentence = ""
            setContent {
                heading = saturday.relativeDateHeading(wednesday)
                inSentence = saturday.asRelativeDate(wednesday)
            }
            waitForIdle()
            assertEquals("Last Saturday", heading)
            assertEquals("last Saturday", inSentence)
        }
}
