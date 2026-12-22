package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.stickers.SheetSticker
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.stickers.StickerSize
import app.logdate.feature.print.stickers.forSheet
import app.logdate.feature.print.stickers.isOnDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * What a sticker sheet starts from.
 *
 * @property sticker A sticker to put on it, such as one that was just made.
 * @property sheet A sheet ordered before, to order again as it was.
 * @property to Who that sheet went to.
 */
data class StickerSheetStart(
    val sticker: Uuid? = null,
    val sheet: StickerSheetDraft? = null,
    val to: MailingAddress? = null,
)

/**
 * What is open while a sheet is put together. It isn't part of what gets ordered.
 *
 * @property stickers Everything that can go on a sheet, newest first, or null until it has been read.
 * @property selected The sticker on a sheet that is being changed.
 * @property page Which sheet is in view, from 0.
 */
data class SheetTable(
    val stickers: List<SheetSticker>? = null,
    val selected: Int? = null,
    val page: Int = 0,
)

/** Fills sticker sheets, and takes them through address and review to an order. */
class StickerSheetViewModel(
    start: StickerSheetStart,
    printer: PrintProvider,
    stickers: StickerRepository,
    private val savedState: SavedStateHandle,
    homeCountry: String? = null,
) : PrintFlowViewModel<StickerSheetDraft>(
        kind = Kind,
        first = start.sheet ?: StickerSheetDraft(),
        firstRecipients = listOfNotNull(start.to),
        printer = printer,
        savedState = savedState,
        homeCountry = homeCountry,
    ) {
    private val _table = MutableStateFlow(SheetTable())
    val table: StateFlow<SheetTable> = _table.asStateFlow()

    /** The sticker this was opened with, until it is on the sheet. */
    private var waitingFor: Uuid? = start.sticker.takeIf { savedState.get<Boolean>(SAVED_OPENED) == null }

    /** The stickers there were when a new one was asked for, so the new one can be told apart. */
    private var knownBeforeNew: Set<Uuid>? = null

    init {
        savedState[SAVED_OPENED] = true
        viewModelScope.launch {
            stickers.observeStickers().collect { all -> showStickers(all.map { it.forSheet() }.filter { it.artwork.isOnDevice }) }
        }
    }

    private fun showStickers(all: List<SheetSticker>) {
        _table.update { it.copy(stickers = all) }
        val before = knownBeforeNew
        val arrived = all.filter { it.id == waitingFor || (before != null && it.id !in before) }
        if (arrived.isEmpty()) return
        waitingFor = null
        knownBeforeNew = null
        arrived.forEach(::add)
    }

    /** Call when the sticker maker is opened from here, so what is made there lands on the sheet. */
    fun expectNew() {
        knownBeforeNew =
            _table.value.stickers
                .orEmpty()
                .map { it.id }
                .toSet()
    }

    fun add(sticker: SheetSticker) = addAndShow(sticker, StickerSize.Medium)

    /** Puts one more of the selected sticker on the sheet, in the same size. */
    fun addAnother() {
        val item = selectedItem() ?: return
        addAndShow(state.value.draft.sticker(item), item.size)
    }

    private fun addAndShow(
        sticker: SheetSticker,
        size: StickerSize,
    ) {
        editDraft { it.add(sticker, size) }
        val draft = state.value.draft
        val added = draft.items.lastOrNull() ?: return
        _table.update { it.copy(page = draft.pageOf(added.id)) }
    }

    fun select(itemId: Int?) = _table.update { it.copy(selected = itemId) }

    fun resize(size: StickerSize) {
        val item = selectedItem() ?: return
        editDraft { it.resize(item.id, size) }
        _table.update { it.copy(page = state.value.draft.pageOf(item.id)) }
    }

    fun remove() {
        val item = selectedItem() ?: return
        editDraft { it.remove(item.id) }
        _table.update { it.copy(selected = null, page = it.page.coerceIn(0, lastPage())) }
    }

    fun fill() = editDraft { it.filled(_table.value.stickers.orEmpty()) }

    fun showPage(page: Int) = _table.update { it.copy(page = page.coerceIn(0, lastPage()), selected = null) }

    private fun selectedItem() =
        state.value.draft.items
            .find { it.id == _table.value.selected }

    private fun lastPage() = (state.value.draft.sheets.size - 1).coerceAtLeast(0)

    private fun StickerSheetDraft.pageOf(itemId: Int): Int =
        sheets.indexOfFirst { sheet -> sheet.any { it.item.id == itemId } }.coerceAtLeast(0)

    private companion object {
        const val SAVED_OPENED = "print.stickerSheetOpened"
        val Kind =
            PrintFlowKind(
                savedAs = "print.stickerSheetDraft",
                serializer = StickerSheetDraft.serializer(),
                making = listOf(PrintStep.Sheet),
                item = PrintedItem::Stickers,
                isReady = { it.items.isNotEmpty() },
            )
    }
}
