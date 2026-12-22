@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.book.BookCover
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookSource
import app.logdate.feature.print.book.BookSources
import app.logdate.feature.print.book.PageStyle
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.ui.BookContent
import app.logdate.feature.print.ui.BookStart
import app.logdate.feature.print.ui.BookViewModel
import app.logdate.feature.print.ui.OrdersContent
import app.logdate.feature.print.ui.OrdersViewModel
import app.logdate.feature.print.ui.actions
import app.logdate.feature.print.ui.bookActions
import app.logdate.feature.print.ui.flowActions
import app.logdate.ui.foldable.FoldablePosture
import kotlinx.coroutines.cancel
import java.io.File
import kotlin.test.Test
import kotlin.uuid.Uuid

/**
 * Draws the book screens at the sizes they have to work at, into `build/reports/print`.
 *
 * Set `LOGDATE_SCENE_PHOTOS` to a folder of JPEG pictures to use those instead of the sample one.
 */
@OptIn(ExperimentalTestApi::class)
class BookScenesTest {
    @Test fun phoneStart() = scene("book-phone-start")

    @Test fun phoneNothing() = scene("book-phone-nothing", sources = emptyList())

    @Test fun phonePages() = scene("book-phone-pages") { pages() }

    @Test fun phonePicture() = scene("book-phone-picture") { picture() }

    @Test fun phoneWords() =
        scene("book-phone-words") {
            next()
            openAt(2)
            select(4)
        }

    @Test fun phoneCover() = scene("book-phone-cover") { cover() }

    @Test fun phoneFramedCover() =
        scene("book-phone-cover-framed") {
            cover()
            changeCover { it.copy(style = FrontStyle.Framed) }
        }

    @Test fun phoneReview() = scene("book-phone-review") { review() }

    @Test fun phonePlaced() = scene("book-phone-placed") { review().also { pay { pdf } } }

    @Test fun phonePreview() = scene("book-phone-preview", act = { preview() }) { cover() }

    @Test fun phoneTurning() = scene("book-phone-turning", act = { preview(isTurning = true) }) { pages() }

    @Test fun phoneOpening() = scene("book-phone-opening", act = { preview(isTurning = true) }) { cover() }

    @Test fun phoneDark() = scene("book-phone-dark", isDark = true) { pages() }

    @Test fun phoneLargeText() = scene("book-phone-large-text", fontScale = 2f) { picture() }

    @Test fun phoneRightToLeft() = scene("book-phone-rtl", direction = LayoutDirection.Rtl) { pages() }

    @Test fun landscapePhone() = scene("book-landscape-phone", 800, 360) { pages() }

    @Test fun landscapeTurning() = scene("book-landscape-turning", 800, 360, act = { preview(isTurning = true) }) { pages() }

    @Test fun openFoldable() = scene("book-open-foldable", 840, 960) { pages() }

    @Test fun book() = scene("book-book", 840, 960, posture = FoldablePosture.Book) { picture() }

    @Test fun tabletop() = scene("book-tabletop", 840, 960, posture = FoldablePosture.Tabletop) { pages() }

    @Test fun tablet() = scene("book-tablet-landscape", 1280, 800) { picture() }

    @Test fun desktop() = scene("book-desktop", 1440, 900) { cover() }

    @Test fun orders() =
        runDesktopComposeUiTest(width = 400 * SCENE_SCALE, height = 860 * SCENE_SCALE) {
            val printer = PretendPrinter(FakeOrderStore())
            val book = BookViewModel(BookStart(to = ana), printer, SampleSources(), SavedStateHandle(), "US")
            val orders = OrdersViewModel(printer)
            draw("book-orders", null, 400, 860, isDark = false, fontScale = 1f, prepare = {
                book.review()
                waitUntil(timeoutMillis = 5_000) { book.state.value.work == null }
                book.pay { pdf }
                waitUntil(timeoutMillis = 5_000) { book.state.value.work == null }
            }) {
                val state by orders.state.collectAsState()
                OrdersContent(state, orders.actions({}, {}, {}, {}))
            }
            book.viewModelScope.cancel()
            orders.viewModelScope.cancel()
        }

    private fun BookViewModel.pages() {
        next()
        openAt(1)
    }

    private fun BookViewModel.picture() {
        next()
        openAt(2)
        select(2)
    }

    private fun BookViewModel.cover() = repeat(2) { next() }

    private fun BookViewModel.review() = repeat(4) { next() }

    private fun ComposeUiTest.preview(isTurning: Boolean = false) {
        onNodeWithContentDescription("Preview").performClick()
        waitForIdle()
        if (!isTurning) return
        onRoot().performTouchInput {
            down(percentOffset(0.85f, 0.4f))
            repeat(10) { moveBy(percentOffset(-0.05f, 0f)) }
        }
    }

    private fun scene(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        isDark: Boolean = false,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
        sources: List<BookSource> = sampleSources,
        act: ComposeUiTest.() -> Unit = {},
        prepare: BookViewModel.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = width * SCENE_SCALE, height = height * SCENE_SCALE) {
        val model = BookViewModel(BookStart(to = ana), PretendPrinter(FakeOrderStore()), SampleSources(sources), SavedStateHandle(), "US")
        draw(name, posture, width, height, isDark, fontScale, direction, act, {
            model.prepare()
            // The pretend printer takes a moment to answer.
            waitUntil(timeoutMillis = 5_000) { model.state.value.work == null }
        }) { Book(model) }
        // Otherwise it goes on watching its orders during the tests after this one.
        model.viewModelScope.cancel()
    }

    @Composable
    private fun Book(model: BookViewModel) {
        val state by model.state.collectAsState()
        val desk by model.desk.collectAsState()
        BookContent(
            state = state,
            desk = desk,
            actions = model.flowActions(onClose = {}, onContacts = {}, onPay = {}, onSaveFile = {}),
            bookActions = model.bookActions(),
        )
    }

    private class SampleSources(
        private val all: List<BookSource> = sampleSources,
    ) : BookSources {
        override suspend fun all() = all

        override suspend fun make(source: BookSource): BookDraft {
            val styles = listOf(PageStyle.EdgeToEdge, PageStyle.EdgeToEdge, PageStyle.TwoPages, PageStyle.Framed)
            val items =
                List(24) { index ->
                    when {
                        index == 0 -> {
                            BookItem.Words(0, source.title)
                        }

                        index % 8 == 4 -> {
                            BookItem.Words(index, "Jul 1$index", LAKE)
                        }

                        else -> {
                            BookItem.Picture(
                                index,
                                photo(index),
                                caption = if (index % 3 == 2) "Down at the lake" else "",
                                style = styles[index % styles.size],
                            )
                        }
                    }
                }
            return BookDraft(source.id, source.title, BookCover(source.coverUri), items, leftOut = 3)
        }
    }

    private companion object {
        val pdf = "%PDF-1.4".encodeToByteArray()
        val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
        const val LAKE =
            "We rowed out before breakfast and the water was so flat that you could see the whole hill in it. " +
                "Theo caught nothing and said it was the best morning of the year."

        val photos =
            System
                .getenv("LOGDATE_SCENE_PHOTOS")
                ?.let { File(it).listFiles().orEmpty().sorted() }
                ?: listOf(File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile)

        fun photo(index: Int) = photos[index % photos.size].toURI().toString()

        val sampleSources =
            listOf(
                BookSource.Year(2026, photo(1)),
                BookSource.Year(2025, photo(2)),
                BookSource.OfJournal(Uuid.random(), "Lake house", photo(3), 42),
                BookSource.OfJournal(Uuid.random(), "Theo", photo(4), 1),
            )
    }
}
