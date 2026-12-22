@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import app.logdate.feature.print.stickers.CutSticker
import app.logdate.feature.print.stickers.SheetSticker
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.stickers.StickerSize
import app.logdate.feature.print.stickers.cutSticker
import app.logdate.feature.print.stickers.rememberCutStickers
import app.logdate.feature.print.stickers.stickerSheetFile
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_sheet_file_name
import logdate.client.feature.print.generated.resources.print_step_sheet
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/**
 * Fills sticker sheets and orders them.
 *
 * @param onNewSticker opens the sticker maker, or null where stickers can't be made
 */
@Composable
internal fun StickerSheetScreen(
    start: StickerSheetStart,
    onClose: () -> Unit,
    onNewSticker: (() -> Unit)?,
    viewModel: StickerSheetViewModel = koinViewModel { parametersOf(start) },
) {
    val state by viewModel.state.collectAsState()
    val table by viewModel.table.collectAsState()
    StickerSheetContent(
        state = state,
        table = table,
        cuts = rememberCutStickers(state.draft),
        actions = rememberPrintFlowActions(viewModel, stringResource(Res.string.print_sheet_file_name), rememberSheetFileMaker(), onClose),
        sheetActions = remember(viewModel, onNewSticker) { viewModel.sheetActions(onNewSticker) },
    )
}

/** What someone can do with the stickers on a sheet. */
internal class SheetActions(
    val onNew: (() -> Unit)?,
    val onAdd: (SheetSticker) -> Unit,
    val onFill: () -> Unit,
    val onSelect: (Int?) -> Unit,
    val onResize: (StickerSize) -> Unit,
    val onAddAnother: () -> Unit,
    val onRemove: () -> Unit,
    val onPage: (Int) -> Unit,
)

internal fun StickerSheetViewModel.sheetActions(onNewSticker: (() -> Unit)?) =
    SheetActions(
        onNew =
            onNewSticker?.let { openMaker ->
                {
                    expectNew()
                    openMaker()
                }
            },
        onAdd = ::add,
        onFill = ::fill,
        onSelect = ::select,
        onResize = ::resize,
        onAddAnother = ::addAnother,
        onRemove = ::remove,
        onPage = ::showPage,
    )

/** Draws print files, away from the main thread. */
@Composable
private fun rememberSheetFileMaker(): suspend (StickerSheetDraft) -> ByteArray? {
    val context = LocalPlatformContext.current
    return remember(context) {
        { draft ->
            val cuts = draft.stickers.mapNotNull { sticker -> cutSticker(context, sticker)?.let { sticker.id to it } }.toMap()
            withContext(Dispatchers.Default) { stickerSheetFile(draft, cuts) }
        }
    }
}

/** @param cuts the stickers that are ready to be drawn */
@Composable
internal fun StickerSheetContent(
    state: PrintFlowState<StickerSheetDraft>,
    table: SheetTable,
    cuts: Map<Uuid, CutSticker>,
    actions: PrintFlowActions,
    sheetActions: SheetActions,
) {
    val isMaking = state.step == PrintStep.Sheet
    val sample =
        state.draft.stickers
            .firstOrNull()
            ?.let { cuts[it.id] }
    PrintFlowContent(
        state = state,
        actions = actions,
        sample = remember(sample) { sample?.let { BitmapPainter(it.image) } },
        makingTitle = { stringResource(Res.string.print_step_sheet) },
        stage = { modifier, _, isCelebrated ->
            StickerSheetStage(
                draft = state.draft,
                cuts = cuts,
                page = table.page,
                onPage = sheetActions.onPage,
                modifier = modifier,
                isCelebrated = isCelebrated,
                selected = table.selected.takeIf { isMaking },
                onSelect = sheetActions.onSelect.takeIf { isMaking },
            )
        },
        making = { shown -> SheetPanel(shown.draft, table, sheetActions) },
        preview = { close -> StickerSheetPreview(state.draft, cuts, startPage = table.page, onClose = close) },
    )
}
