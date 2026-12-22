package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.book.BookCover
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookSource
import app.logdate.feature.print.book.BookSources
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintedItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What a book starts from.
 *
 * @property source The [BookSource.id] to choose first. The first one there is when null.
 * @property book A book ordered before, to order again as it was.
 * @property to Who that book went to.
 */
data class BookStart(
    val source: String? = null,
    val book: BookDraft? = null,
    val to: MailingAddress? = null,
)

/**
 * What is open while a book is made. It isn't part of what gets ordered.
 *
 * @property sources Everything a book can be made from, or null until it has been read.
 * @property making The [BookSource.id] whose pages are being put together.
 * @property spread Which pages the book is open at.
 * @property selected The item whose page is being changed.
 */
data class BookDesk(
    val sources: List<BookSource>? = null,
    val making: String? = null,
    val spread: Int = 1,
    val selected: Int? = null,
)

/** Makes a book, and takes it through address and review to an order. */
class BookViewModel(
    start: BookStart,
    printer: PrintProvider,
    private val library: BookSources,
    savedState: SavedStateHandle,
    homeCountry: String? = null,
) : PrintFlowViewModel<BookDraft>(
        kind = Kind,
        first = start.book ?: BookDraft(),
        firstRecipients = listOfNotNull(start.to),
        printer = printer,
        savedState = savedState,
        homeCountry = homeCountry,
    ) {
    private val _desk = MutableStateFlow(BookDesk())
    val desk: StateFlow<BookDesk> = _desk.asStateFlow()
    private var making: Job? = null

    init {
        viewModelScope.launch {
            val sources = attempt("Could not read what books can be made from") { library.all() }.orEmpty()
            _desk.update { it.copy(sources = sources) }
            // A book that was kept or ordered before stays as it is.
            val isNew =
                state.value.draft.source
                    .isEmpty()
            if (isNew) (sources.find { it.id == start.source } ?: sources.firstOrNull())?.let(::choose)
        }
    }

    /** Starts over from [source]. */
    fun choose(source: BookSource) {
        if (source.id == state.value.draft.source && _desk.value.making == null) return
        making?.cancel()
        _desk.update { it.copy(making = source.id, spread = 1, selected = null) }
        making =
            viewModelScope.launch {
                val book = attempt("Could not make a book") { library.make(source) }
                if (book != null) editDraft { book }
                _desk.update { it.copy(making = null) }
            }
    }

    fun openAt(spread: Int) = _desk.update { it.copy(spread = spread.coerceIn(0, lastSpread()), selected = null) }

    fun select(itemId: Int?) = _desk.update { it.copy(selected = itemId) }

    /** Changes the selected item, and keeps its page in view when that moves it. */
    fun change(change: (BookItem) -> BookItem) {
        val id = _desk.value.selected ?: return
        editDraft { it.change(id, change) }
        val spread = state.value.draft.spreadOf(id) ?: return
        val isInView =
            state.value.draft.spreads
                .getOrNull(_desk.value.spread)
                ?.let { it.left?.item?.id == id || it.right?.item?.id == id } == true
        if (!isInView) _desk.update { it.copy(spread = spread) }
    }

    fun remove() {
        val id = _desk.value.selected ?: return
        // An empty book can't be ordered or opened, so the last page stays.
        if (state.value.draft.items.size <= 1) return
        editDraft { it.remove(id) }
        _desk.update { it.copy(selected = null, spread = it.spread.coerceIn(0, lastSpread())) }
    }

    /** Changes the title on the cover, and on the first page while it says the same. */
    fun rename(title: String) =
        editDraft { book ->
            val short = title.take(BookDraft.TITLE_MAX)
            val items =
                book.items.map { item ->
                    if (item.id == 0 && item is BookItem.Words && item.heading == book.title) item.copy(heading = short) else item
                }
            book.copy(title = short, items = items)
        }

    fun changeCover(change: (BookCover) -> BookCover) = editDraft { it.copy(cover = change(it.cover)) }

    private fun lastSpread() = (state.value.draft.spreads.size - 1).coerceAtLeast(0)

    private companion object {
        val Kind =
            PrintFlowKind(
                savedAs = "print.bookDraft",
                serializer = BookDraft.serializer(),
                making = listOf(PrintStep.Book, PrintStep.Pages, PrintStep.Cover),
                item = PrintedItem::Book,
                isReady = { it.items.isNotEmpty() && it.title.isNotBlank() },
            )
    }
}
