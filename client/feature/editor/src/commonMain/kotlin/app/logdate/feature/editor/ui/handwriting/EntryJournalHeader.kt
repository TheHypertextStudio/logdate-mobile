@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.editor.ui.handwriting

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.layout.LocalEntryChromeHeight
import app.logdate.shared.model.Journal
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.close
import logdate.client.feature.editor.generated.resources.entry_page_choose_journal
import logdate.client.feature.editor.generated.resources.entry_page_drafts_count
import logdate.client.feature.editor.generated.resources.entry_page_entry
import logdate.client.feature.editor.generated.resources.entry_page_float
import logdate.client.feature.editor.generated.resources.entry_page_options
import logdate.client.feature.editor.generated.resources.entry_page_save
import logdate.client.feature.editor.generated.resources.save_entry
import logdate.client.feature.editor.generated.resources.saving
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun EntryJournalHeader(
    journal: Journal?,
    journalSelected: Boolean,
    availableJournals: List<Journal>,
    onSelectJournal: ((Journal) -> Unit)?,
    onJournalSelection: () -> Unit,
    onExit: () -> Unit,
    onSave: () -> Unit,
    saveEnabled: Boolean,
    saveInProgress: Boolean,
    onShowDrafts: (() -> Unit)?,
    draftCount: Int,
    modifier: Modifier = Modifier,
    onFloat: (() -> Unit)? = null,
) {
    var optionsOpen by remember { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val entryTitle = stringResource(Res.string.entry_page_entry)
    val saveDescription = stringResource(Res.string.save_entry)
    val savingDescription = stringResource(Res.string.saving)
    val chooserLabel =
        if (journalSelected) {
            journal?.title.orEmpty()
        } else {
            stringResource(
                Res.string.entry_page_choose_journal,
            )
        }
    val labelMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Save becomes a check button whenever the word would leave the journal's name too little room.
        val labelWidth =
            with(density) {
                labelMeasurer
                    .measure(chooserLabel, labelStyle, maxLines = 1)
                    .size.width
                    .toDp()
            }
        val optionsWidth = if (onShowDrafts != null) HeaderActionSize + Spacing.sm else 0.dp
        val fixed = Spacing.lg * 2 + CloseTargetWidth + Spacing.sm * 2 + optionsWidth + ChooserChromeWidth
        val narrow = maxWidth < 360.dp || maxWidth - fixed - labelWidth < SaveWordWidth
        EntryHeaderSlots(
            Modifier
                .fillMaxWidth()
                .height(LocalEntryChromeHeight.current)
                .padding(horizontal = Spacing.lg)
                .testTag("entry_mode_overview")
                .semantics { paneTitle = entryTitle },
            start = {
                FilledTonalIconButton(
                    onClick = onExit,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = StoryChrome),
                ) { Icon(Icons.Outlined.Close, stringResource(Res.string.close)) }
            },
            center = {
                EntryJournalChooser(journal, journalSelected, availableJournals, onSelectJournal, onJournalSelection)
            },
            end = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
                ) {
                    val saveModifier =
                        Modifier.height(40.dp).semantics {
                            contentDescription = saveDescription
                            if (saveInProgress) stateDescription = savingDescription
                            liveRegion = LiveRegionMode.Polite
                        }
                    ContentSwap(targetState = narrow) { compactSave ->
                        if (compactSave) {
                            FilledIconButton(
                                onClick = onSave,
                                enabled = saveEnabled && !saveInProgress,
                                modifier = saveModifier.size(40.dp),
                            ) {
                                ContentSwap(targetState = saveInProgress, contentAlignment = Alignment.Center) {
                                    saving,
                                    ->
                                    if (saving) {
                                        LoadingIndicator(Modifier.size(20.dp))
                                    } else {
                                        Icon(Icons.Outlined.Check, null, Modifier.size(20.dp))
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = onSave,
                                enabled = saveEnabled && !saveInProgress,
                                modifier = saveModifier,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                ContentSwap(
                                    targetState =
                                        if (saveInProgress) {
                                            SaveLabel.Saving
                                        } else if (largeText) {
                                            SaveLabel.Check
                                        } else {
                                            SaveLabel.Word
                                        },
                                    contentAlignment = Alignment.Center,
                                ) { label ->
                                    when (label) {
                                        SaveLabel.Saving -> LoadingIndicator(Modifier.size(20.dp))
                                        SaveLabel.Check -> Icon(Icons.Outlined.Check, null, Modifier.size(20.dp))
                                        SaveLabel.Word -> Text(stringResource(Res.string.entry_page_save), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    @StaticBranch(StaticBranchReason.OptionalSlot)
                    if (onShowDrafts != null) {
                        Box {
                            FilledTonalIconButton(onClick = { optionsOpen = true }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.MoreVert, stringResource(Res.string.entry_page_options))
                            }
                            DropdownMenu(optionsOpen, { optionsOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.entry_page_drafts_count, draftCount)) },
                                    enabled = draftCount > 0,
                                    modifier = Modifier.testTag("entry_open_drafts"),
                                    onClick = {
                                        optionsOpen = false
                                        onShowDrafts()
                                    },
                                )
                                @StaticBranch(StaticBranchReason.OptionalSlot)
                                if (onFloat != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.entry_page_float)) },
                                        leadingIcon = { Icon(Icons.Outlined.PictureInPictureAlt, null) },
                                        modifier = Modifier.testTag("entry_float"),
                                        onClick = {
                                            optionsOpen = false
                                            onFloat()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

private val HeaderActionSize = 40.dp

/** Close keeps a full 48dp touch target at the header's start. */
private val CloseTargetWidth = 48.dp

/** The journal chooser's padding and chevron around its label. */
private val ChooserChromeWidth = 50.dp

/** The Save button with its word rather than a check. */
private val SaveWordWidth = 64.dp

/** Centers the chooser on the header when it fits there, and otherwise gives it all the room between the actions. */
@Composable
private fun EntryHeaderSlots(
    modifier: Modifier,
    start: @Composable () -> Unit,
    center: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Layout(content = {
        Box { start() }
        Box { center() }
        Box { end() }
    }, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leading = measurables[0].measure(loose)
        val trailing = measurables[2].measure(loose)
        val gap = Spacing.sm.roundToPx()
        // The center gets all the room between the two sides, so a journal name shows in full whenever it can.
        val start = leading.width + gap
        val end = constraints.maxWidth - trailing.width - gap
        val middle = measurables[1].measure(loose.copy(maxWidth = (end - start).coerceAtLeast(0)))
        // Centered on the screen when it fits there; otherwise it shifts toward the narrower side.
        val middleX =
            ((constraints.maxWidth - middle.width) / 2).coerceIn(start, (end - middle.width).coerceAtLeast(start))
        layout(constraints.maxWidth, constraints.maxHeight) {
            leading.placeRelative(0, (constraints.maxHeight - leading.height) / 2)
            middle.placeRelative(middleX, (constraints.maxHeight - middle.height) / 2)
            trailing.placeRelative(constraints.maxWidth - trailing.width, (constraints.maxHeight - trailing.height) / 2)
        }
    }
}

private enum class SaveLabel { Saving, Check, Word }
