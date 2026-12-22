@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookPainter
import app.logdate.feature.print.book.bookFile
import app.logdate.feature.print.book.rememberBookPainter
import app.logdate.feature.print.card.THUMB_PX
import app.logdate.feature.print.card.loadCardPhoto
import app.logdate.feature.print.product.PrintProducts
import app.logdate.ui.motion.ContentSwap
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_book_closed
import logdate.client.feature.print.generated.resources.print_book_file_name
import logdate.client.feature.print.generated.resources.print_cover
import logdate.client.feature.print.generated.resources.print_new_book
import logdate.client.feature.print.generated.resources.print_pages
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Makes a book from a year or a journal, and orders it. */
@Composable
internal fun BookScreen(
    start: BookStart,
    onClose: () -> Unit,
    viewModel: BookViewModel = koinViewModel { parametersOf(start) },
) {
    val state by viewModel.state.collectAsState()
    val desk by viewModel.desk.collectAsState()
    BookContent(
        state = state,
        desk = desk,
        actions = rememberPrintFlowActions(viewModel, stringResource(Res.string.print_book_file_name), rememberBookFileMaker(), onClose),
        bookActions = remember(viewModel) { viewModel.bookActions() },
    )
}

internal fun BookViewModel.bookActions() =
    BookActions(
        onChoose = ::choose,
        onOpenAt = ::openAt,
        onSelect = ::select,
        onChange = ::change,
        onRemove = ::remove,
        onRename = ::rename,
        onChangeCover = ::changeCover,
    )

/** Draws print files, away from the main thread. */
@Composable
private fun rememberBookFileMaker(): suspend (BookDraft) -> ByteArray? {
    val context = LocalPlatformContext.current
    val painter = rememberBookPainter(MaterialTheme.typography.bodyLarge, isForFile = true)
    return remember(context, painter) {
        { book ->
            withContext(Dispatchers.Default) { bookFile(book, painter) { uri -> loadCardPhoto(context, uri, isForFile = true, FILE_PX) } }
        }
    }
}

@Composable
internal fun BookContent(
    state: PrintFlowState<BookDraft>,
    desk: BookDesk,
    actions: PrintFlowActions,
    bookActions: BookActions,
) {
    val book = state.draft
    val painter = rememberBookPainter(MaterialTheme.typography.bodyLarge)
    val isOpen = state.step == PrintStep.Pages
    val stage = BookOnStage(book, painter, rememberBookPhotos(book.photosNear(desk.spread + 1)))
    PrintFlowContent(
        state = state,
        actions = actions,
        sample = rememberBookSample(book),
        makingTitle = {
            stringResource(
                when (it) {
                    PrintStep.Pages -> Res.string.print_pages
                    PrintStep.Cover -> Res.string.print_cover
                    else -> Res.string.print_new_book
                },
            )
        },
        opensOn = PrintStep.Pages,
        stage = { modifier, room, isCelebrated ->
            BookStage(
                stage = stage,
                spread = desk.spread.takeIf { isOpen },
                onSpread = bookActions.onOpenAt,
                modifier = modifier,
                selected = desk.selected,
                onSelect = bookActions.onSelect,
                isCelebrated = isCelebrated,
                liesOnFold = room == StageRoom.Halves,
            )
        },
        making = { shown -> MakingPanel(shown, desk, painter, bookActions) },
        preview = { close -> BookPreview(book, painter, startPosition = if (isOpen) desk.spread + 1 else 0, onClose = close) },
    )
}

@Composable
private fun MakingPanel(
    state: PrintFlowState<BookDraft>,
    desk: BookDesk,
    painter: BookPainter,
    actions: BookActions,
) {
    val book = state.draft
    ContentSwap(state.step) { step ->
        when (step) {
            PrintStep.Pages -> {
                PanelSection { PagesPanel(book, desk, BookOnStage(book, painter, rememberBookPhotos(book.pictureUris, THUMB_PX)), actions) }
            }

            PrintStep.Cover -> {
                PanelSection { CoverPanel(book, actions) }
            }

            else -> {
                PanelSection { SourcePanel(book, desk, actions.onChoose) }
            }
        }
    }
}

private val BookDraft.pictureUris: Set<String> get() = items.filterIsInstance<BookItem.Picture>().map { it.uri }.toSet()

/** A small copy of the cover picture that the screen gets its colors from. */
@Composable
internal fun rememberBookSample(book: BookDraft): Painter? {
    val context = LocalPlatformContext.current
    val sample by produceState<Painter?>(null, book.cover.uri) {
        value = book.cover.uri?.let { loadCardPhoto(context, it, isForFile = true, SAMPLE_PX) }
    }
    return sample
}

/** The cover by itself, for a list. */
@Composable
internal fun BookCoverThumb(
    book: BookDraft,
    modifier: Modifier = Modifier,
) {
    val stage =
        BookOnStage(
            book,
            rememberBookPainter(MaterialTheme.typography.bodyLarge),
            rememberBookPhotos(setOfNotNull(book.cover.uri), THUMB_PX),
        )
    val label = stringResource(Res.string.print_book_closed, book.title)
    Spacer(
        modifier.aspectRatio(1f).semantics { contentDescription = label }.drawBehind {
            val trim = PrintProducts.photoBook(PrintProducts.BOOK_MIN_PAGES).trim
            val scale = size.width / trim.width
            clipRect {
                translate(-trim.left * scale, -trim.top * scale) {
                    with(stage.painter) { drawCover(book, book.cover.uri?.let { stage.photos[it] }, scale) }
                }
            }
        },
    )
}

/** Enough for one page at the sharpness it is printed in. */
private const val FILE_PX = 1800
private const val SAMPLE_PX = 128
