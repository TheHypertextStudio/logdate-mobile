@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.logdate.shared.model.Journal
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EntryJournalHeaderFitTest {
    @Test
    fun `the journal chooser shows its whole label on a small phone`() {
        val lisbon = Journal(title = "Summer in Lisbon")
        listOf(
            Triple(null, false, "Choose journal"),
            Triple(lisbon, true, lisbon.title),
        ).forEach { (journal, selected, label) ->
            runDesktopComposeUiTest {
                setContent {
                    MaterialTheme {
                        Box(Modifier.width(360.dp)) {
                            EntryJournalHeader(
                                journal = journal,
                                journalSelected = selected,
                                availableJournals = listOfNotNull(journal),
                                onSelectJournal = {},
                                onJournalSelection = {},
                                onExit = {},
                                onSave = {},
                                saveEnabled = true,
                                saveInProgress = false,
                                onShowDrafts = {},
                                draftCount = 2,
                            )
                        }
                    }
                }
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(label)
                    .fetchSemanticsNode()
                    .config[SemanticsActions.GetTextLayoutResult]
                    .action
                    ?.invoke(layouts)
                val text = layouts.single()
                assertFalse(text.isLineEllipsized(0), "\"$label\" is cut off")
                assertTrue(
                    text.multiParagraph.intrinsics.maxIntrinsicWidth <= text.size.width,
                    "\"$label\" needs ${text.multiParagraph.intrinsics.maxIntrinsicWidth}px but has ${text.size.width}px",
                )
            }
        }
    }
}
