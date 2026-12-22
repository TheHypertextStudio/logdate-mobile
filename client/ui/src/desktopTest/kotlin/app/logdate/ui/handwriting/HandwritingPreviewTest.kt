@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.handwriting

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.HandwritingDocument
import app.logdate.ui.platform.LocalScreenReaderOverride
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HandwritingPreviewTest {
    @Test
    fun unreadableInkHasAnExplicitPreservedRecordState() =
        runComposeUiTest {
            setContent { MaterialTheme { HandwritingPreview(HandwritingDocument(), unreadable = true) } }
            onNodeWithText("Handwriting unavailable. Original ink is preserved.").assertExists()
        }

    @Test
    fun `a screen reader hears the written words`() =
        runComposeUiTest {
            setContent { WithReader(screenReaderOn = true) }
            waitUntil { onAllNodesWithContentDescription("Handwriting: Went to the lake").fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `handwriting is only recognized while a screen reader is on`() =
        runComposeUiTest {
            setContent { WithReader(screenReaderOn = false) }
            mainClock.advanceTimeBy(5_000)
            onNodeWithContentDescription("Original handwriting").assertExists()
            assertEquals(0, reads)
        }

    private var reads = 0

    @Composable
    private fun WithReader(screenReaderOn: Boolean) {
        val reader =
            remember {
                object : HandwritingReader {
                    override suspend fun read(document: HandwritingDocument): String {
                        reads++
                        return "Went to the lake"
                    }
                }
            }
        CompositionLocalProvider(LocalScreenReaderOverride provides screenReaderOn, LocalHandwritingReader provides reader) {
            MaterialTheme { HandwritingPreview(HandwritingDocument(), Modifier.size(100.dp)) }
        }
    }
}
