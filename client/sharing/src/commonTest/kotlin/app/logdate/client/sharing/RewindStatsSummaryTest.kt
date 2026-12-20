package app.logdate.client.sharing

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RewindStatsSummaryTest {
    @Test
    fun keepsakeFieldsAndDefaultsMatchContract() =
        runTest {
            val summary =
                RewindStatsSummary(
                    title = "2025 in review",
                    subtitle = "Jan 1 to Dec 31",
                    counters = listOf(RewindStatsSummary.Counter("entries", 12)),
                    highlights = listOf(RewindStatsSummary.Highlight("where", "Portland")),
                )

            assertFalse(summary.annualEdition)
            assertEquals("", summary.closingNote)
            assertTrue(summary.photoUris.isEmpty())
            assertEquals(SummaryRenderResult.Unsupported, NoOpRewindStatsSummaryRenderer.render(summary))

            val annual = summary.copy(annualEdition = true, closingNote = "Moved across town.")
            assertTrue(annual.annualEdition)
            assertEquals("Moved across town.", annual.closingNote)
        }
}
