@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.shared.model.Journal
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.entry_page_choose_journal
import org.jetbrains.compose.resources.stringResource

/**
 * The journal the entry goes into, as a tonal pill that morphs on press and opens a grouped menu.
 * The pill and its ripple share one shape, and the chosen journal is the menu's selected item.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun EntryJournalChooser(
    journal: Journal?,
    journalSelected: Boolean,
    availableJournals: List<Journal>,
    onSelectJournal: ((Journal) -> Unit)?,
    onJournalSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = MotionScheme.expressive().fastSpatialSpec(),
    )
    Box(modifier) {
        FilledTonalButton(
            onClick = { open = true },
            shapes = ButtonDefaults.shapes(),
            colors =
                ButtonDefaults
                    .filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            contentPadding = PaddingValues(start = 16.dp, end = 10.dp),
            modifier = Modifier.heightIn(min = ButtonDefaults.MinHeight).testTag("entry_journal_chooser"),
        ) {
            Text(
                if (journalSelected) journal?.title.orEmpty() else stringResource(Res.string.entry_page_choose_journal),
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // A long name steps its type down before anything is cut off.
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = ChooserMinFontSize,
                        maxFontSize = MaterialTheme.typography.labelLarge.fontSize,
                        stepSize = 0.5.sp,
                    ),
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp).rotate(chevronTurn))
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                availableJournals.forEachIndexed { index, item ->
                    val chosen = journalSelected && item.id == journal?.id
                    SelectableDropdownMenuItem(
                        selected = chosen,
                        onClick = {
                            onSelectJournal?.invoke(item) ?: onJournalSelection()
                            open = false
                        },
                        text = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        shapes = MenuDefaults.itemShape(index = index, count = availableJournals.size),
                        selectedLeadingIcon = { Icon(Icons.Outlined.Check, null) },
                    )
                }
            }
        }
    }
}

/** The smallest the chooser's label gets before a very long name is shortened. */
private val ChooserMinFontSize = 11.sp
