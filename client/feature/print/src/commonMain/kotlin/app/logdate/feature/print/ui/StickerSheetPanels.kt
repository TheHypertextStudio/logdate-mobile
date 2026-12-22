@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.logdate.client.stickerkit.StickerImage
import app.logdate.feature.print.stickers.SheetItem
import app.logdate.feature.print.stickers.SheetSticker
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.stickers.StickerSize
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_add_another
import logdate.client.feature.print.generated.resources.print_add_sticker
import logdate.client.feature.print.generated.resources.print_fill_sheet
import logdate.client.feature.print.generated.resources.print_more_stickers
import logdate.client.feature.print.generated.resources.print_new_sticker
import logdate.client.feature.print.generated.resources.print_new_sticker_label
import logdate.client.feature.print.generated.resources.print_no_stickers
import logdate.client.feature.print.generated.resources.print_on_sheet
import logdate.client.feature.print.generated.resources.print_remove
import logdate.client.feature.print.generated.resources.print_sheet_full
import logdate.client.feature.print.generated.resources.print_size_large
import logdate.client.feature.print.generated.resources.print_size_medium
import logdate.client.feature.print.generated.resources.print_size_small
import logdate.client.feature.print.generated.resources.print_sticker
import logdate.client.feature.print.generated.resources.print_your_stickers
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Every sticker that can go on the sheet, or the one on it that is being changed. */
@Composable
internal fun SheetPanel(
    draft: StickerSheetDraft,
    table: SheetTable,
    actions: SheetActions,
) {
    val selected = draft.items.find { it.id == table.selected }
    ContentSwap(selected, contentKey = { it?.id }) { item ->
        if (item != null) {
            PanelSection { ItemPanel(item, draft, actions) }
        } else {
            PanelSection { Tray(draft, table.stickers, actions) }
        }
    }
}

@Composable
private fun ItemPanel(
    item: SheetItem,
    draft: StickerSheetDraft,
    actions: SheetActions,
) {
    val name =
        draft.stickers
            .find { it.id == item.sticker }
            ?.name
            .orEmpty()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name.ifBlank { stringResource(Res.string.print_sticker) },
            Modifier.weight(1f).headingText(),
            style = MaterialTheme.typography.titleMedium,
        )
        QuietAction(stringResource(UiRes.string.common_done), { actions.onSelect(null) })
    }
    JoinedChoice(
        options = StickerSize.entries,
        selected = item.size,
        label = {
            stringResource(
                when (it) {
                    StickerSize.Small -> Res.string.print_size_small
                    StickerSize.Medium -> Res.string.print_size_medium
                    StickerSize.Large -> Res.string.print_size_large
                },
            )
        },
        onSelect = actions.onResize,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TonalAction(stringResource(Res.string.print_add_another), actions.onAddAnother, enabled = !draft.isFull, icon = Icons.Outlined.Add)
        QuietAction(stringResource(Res.string.print_remove), actions.onRemove, icon = Icons.Outlined.DeleteOutline)
    }
}

@Composable
private fun Tray(
    draft: StickerSheetDraft,
    stickers: List<SheetSticker>?,
    actions: SheetActions,
) {
    Presence(value = stickers) { all ->
        var shown by rememberSaveable { mutableIntStateOf(FIRST_SHOWN) }
        val canFill = remember(draft, all) { draft.filled(all) != draft }
        Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(stringResource(Res.string.print_your_stickers), Modifier.weight(1f))
                TonalAction(stringResource(Res.string.print_fill_sheet), actions.onFill, enabled = canFill, icon = Icons.Outlined.GridView)
            }
            TrayGrid(all.take(shown), draft, actions)
            Presence(visible = all.size > shown) {
                QuietAction(stringResource(Res.string.print_more_stickers), { shown += MORE_SHOWN })
            }
            Presence(visible = all.isEmpty() && actions.onNew == null) { Hint(stringResource(Res.string.print_no_stickers)) }
            Presence(visible = draft.isFull) { Hint(stringResource(Res.string.print_sheet_full, StickerSheetDraft.MAX_ITEMS)) }
        }
    }
}

@Composable
private fun TrayGrid(
    stickers: List<SheetSticker>,
    draft: StickerSheetDraft,
    actions: SheetActions,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + Spacing.sm) / (TileMinSize + Spacing.sm)).toInt().coerceAtLeast(1)
        // Null stands for the tile that makes a new sticker.
        val tiles = listOfNotNull(actions.onNew).map { null } + stickers
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            tiles.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    row.forEach { sticker -> TrayTile(sticker, draft, actions, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun TrayTile(
    sticker: SheetSticker?,
    draft: StickerSheetDraft,
    actions: SheetActions,
    modifier: Modifier = Modifier,
) {
    ContentSwap(sticker, modifier, contentKey = { it?.id }) { shown ->
        if (shown ==
            null
        ) {
            NewTile { actions.onNew?.invoke() }
        } else {
            StickerTile(shown, draft.count(shown.id), !draft.isFull) { actions.onAdd(shown) }
        }
    }
}

@Composable
private fun NewTile(onClick: () -> Unit) {
    val label = stringResource(Res.string.print_new_sticker_label)
    Surface(
        shape = TileShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier
                .aspectRatio(1f, matchHeightConstraintsFirst = false)
                .clickableButton(onClick = onClick)
                .semantics { contentDescription = label },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null)
            Text(
                stringResource(Res.string.print_new_sticker),
                Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** A sticker to tap onto the sheet, with how many of it are there already. */
@Composable
private fun StickerTile(
    sticker: SheetSticker,
    count: Int,
    canAdd: Boolean,
    onAdd: () -> Unit,
) {
    val label = stringResource(Res.string.print_add_sticker, sticker.name.ifBlank { stringResource(Res.string.print_sticker) })
    val onSheet = pluralStringResource(Res.plurals.print_on_sheet, count, count)
    Box {
        Surface(shape = TileShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box(
                Modifier
                    .aspectRatio(1f)
                    .clickableButton(enabled = canAdd, onClick = onAdd)
                    .semantics {
                        contentDescription = label
                        stateDescription = onSheet
                    }.padding(Spacing.md),
            ) {
                StickerImage(sticker.artwork, sticker.printedStyle, contentDescription = null, Modifier.fillMaxSize())
            }
        }
        Presence(visible = count > 0, modifier = Modifier.align(Alignment.TopEnd)) {
            Box(
                Modifier
                    .padding(Spacing.xs)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .defaultMinSize(BadgeSize, BadgeSize)
                    .padding(horizontal = Spacing.xs)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) { Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

private val TileMinSize = 74.dp
private val TileShape = RoundedCornerShape(18.dp)
private val BadgeSize = 22.dp
private const val FIRST_SHOWN = 23
private const val MORE_SHOWN = 24
