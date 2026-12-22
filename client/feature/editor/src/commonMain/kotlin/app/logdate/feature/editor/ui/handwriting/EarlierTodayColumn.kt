@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.journals.JournalNote
import app.logdate.feature.editor.ui.content.EarlierEntryContext
import app.logdate.feature.editor.ui.layout.EntryPageContentTop
import app.logdate.feature.editor.ui.layout.EntryPageRailMaxWidth
import app.logdate.feature.editor.ui.layout.LocalEntryContentInsets
import app.logdate.feature.editor.ui.layout.clipEntryContentToSafeWindow
import app.logdate.ui.theme.Spacing
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.entry_page_earlier_today
import org.jetbrains.compose.resources.stringResource

/** Both column headings share one height, so their cards start on the same line. */
internal val EntryPageHeadingMinHeight = 48.dp

/** The gap under both column headings when they sit side by side. */
internal val EntryPageHeadingGap = 12.dp

/** Earlier today, with its heading. The page and the writing view share it so its cards keep their place. */
@Composable
internal fun EarlierTodayColumn(
    notes: List<JournalNote>,
    modifier: Modifier = Modifier,
    headingGap: Dp = 8.dp,
    action: @Composable () -> Unit = {},
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(headingGap)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = EntryPageHeadingMinHeight)
                .padding(horizontal = 16.dp)
                .clipEntryContentToSafeWindow(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.entry_page_earlier_today),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
            )
            action()
        }
        Box(Modifier.padding(horizontal = Spacing.lg)) {
            EarlierEntryContext(notes, showHeading = false)
        }
    }
}

/** Earlier today beside the words being written, scrolling on its own. */
@Composable
internal fun EarlierTodayPane(notes: List<JournalNote>) {
    val insets = LocalEntryContentInsets.current.asPaddingValues()
    Box(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = EntryPageContentTop + insets.calculateTopPadding(), bottom = Spacing.lg + insets.calculateBottomPadding()),
        contentAlignment = Alignment.TopCenter,
    ) {
        EarlierTodayColumn(notes, Modifier.widthIn(max = EntryPageRailMaxWidth).padding(end = Spacing.lg), EntryPageHeadingGap)
    }
}
