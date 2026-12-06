package app.logdate.feature.editor.ui.content

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.logdate.feature.editor.ui.common.JournalSelectorDropdown
import app.logdate.shared.model.Journal
import app.logdate.ui.motion.ContentSwap
import kotlin.uuid.Uuid

@Suppress("ktlint:standard:function-naming")
@Composable
fun EditorBottomContent(
    availableJournals: List<Journal>,
    selectedJournalIds: List<Uuid>,
    onJournalSelectionChanged: (List<Uuid>) -> Unit,
    journalSelectorExpanded: Boolean,
    onJournalSelectorExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ContentSwap(targetState = enabled, contentAlignment = Alignment.TopCenter) { selectable ->
            if (selectable) {
                JournalSelectorDropdown(
                    availableJournals = availableJournals,
                    selectedJournalIds = selectedJournalIds,
                    onSelectionChanged = onJournalSelectionChanged,
                    expanded = journalSelectorExpanded,
                    onExpandedChange = onJournalSelectorExpandedChange,
                )
            } else {
                JournalSelectionSummary(availableJournals, selectedJournalIds)
            }
        }
    }
}
