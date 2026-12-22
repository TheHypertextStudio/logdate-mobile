package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.book.BookCover
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookSource
import app.logdate.feature.print.book.BookSources
import app.logdate.feature.print.book.PageStyle
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.order.VirtualClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class BookViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val savedState = SavedStateHandle()
    private val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
    private val year = BookSource.Year(2026, "photo-1")
    private val lake = BookSource.OfJournal(Uuid.random(), "Lake house", "photo-1", 6)
    private val library = FakeSources(listOf(year, lake))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun itStartsFromTheLatestYear() =
        runTest(dispatcher) {
            val model = model()
            assertFalse(model.state.value.canGoOn)
            runCurrent()

            assertEquals(year.id, model.state.value.draft.source)
            assertEquals(listOf(year, lake), model.desk.value.sources)
            assertTrue(model.state.value.canGoOn)
        }

    @Test
    fun itStartsFromTheJournalItWasOpenedFrom() =
        runTest(dispatcher) {
            val model = model(BookStart(source = lake.id))
            runCurrent()

            assertEquals("Lake house", model.state.value.draft.title)
        }

    @Test
    fun choosingAgainBeforeItIsMadeOnlyMakesTheLastOne() =
        runTest(dispatcher) {
            library.wait = CompletableDeferred()
            val model = model()
            runCurrent()
            assertEquals(year.id, model.desk.value.making)

            model.choose(lake)
            library.wait?.complete(Unit)
            runCurrent()

            assertEquals(lake.id, model.state.value.draft.source)
            assertNull(model.desk.value.making)
        }

    @Test
    fun aBookThatWasChangedComesBackAsItWas() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            model.rename("Our year")
            model.select(2)
            model.change { (it as BookItem.Picture).copy(caption = "The dock") }

            val restored = model()
            runCurrent()

            assertEquals(model.state.value.draft, restored.state.value.draft)
        }

    @Test
    fun nothingToMakeABookFromCannotBeOrdered() =
        runTest(dispatcher) {
            library.sources = emptyList()
            val model = model()
            runCurrent()

            assertEquals(emptyList(), model.desk.value.sources)
            assertFalse(model.state.value.canGoOn)
        }

    @Test
    fun thePageBeingChangedStaysInView() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            model.openAt(1)
            model.select(2)
            assertEquals(listOf(1, 2), model.open())

            model.change { (it as BookItem.Picture).copy(style = PageStyle.TwoPages) }

            assertEquals(listOf(2, 2), model.open())
            assertEquals(2, model.desk.value.selected)
        }

    @Test
    fun theLastPageCannotBeRemoved() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            repeat(20) {
                model.select(
                    model.state.value.draft.items
                        .last()
                        .id,
                )
                model.remove()
            }

            assertEquals(1, model.state.value.draft.items.size)
        }

    @Test
    fun aNewTitleIsAlsoOnTheFirstPageUntilThatHasItsOwn() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            model.rename("Our year")
            assertEquals("Our year", model.firstHeading())

            model.select(0)
            model.change { (it as BookItem.Words).copy(heading = "For Ana") }
            model.rename("2026, the good parts")
            assertEquals("For Ana", model.firstHeading())
        }

    @Test
    fun aBookWithoutATitleCannotBeOrdered() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            model.rename(" ")

            assertFalse(model.state.value.canGoOn)
        }

    @Test
    fun aBookCanBeOrderedAndOrderedAgain() =
        runTest(dispatcher) {
            val printer = printer()
            val model = model(BookStart(to = ana), printer)
            runCurrent()
            repeat(4) {
                model.next()
                advanceTimeBy(2.seconds)
            }
            assertEquals(PrintStep.Review, model.state.value.step)
            model.pay { "%PDF-1.4".encodeToByteArray() }
            advanceTimeBy(5.seconds)

            val order =
                model.state.value.orders
                    .single()
            val book = assertIs<PrintedItem.Book>(order.item).book
            assertEquals(model.state.value.draft, book)

            library.sources = listOf(lake)
            savedState.keys().forEach { savedState.remove<Any>(it) }
            val again = model(BookStart(book = book, to = ana))
            runCurrent()
            assertEquals(book, again.state.value.draft, "It isn't made anew")
        }

    private fun BookViewModel.open() =
        state.value.draft.spreads[desk.value.spread]
            .let { listOf(it.left, it.right) }
            .map { it?.item?.id }

    private fun BookViewModel.firstHeading() =
        (
            state.value.draft.items
                .first() as BookItem.Words
        ).heading

    private fun model(
        start: BookStart = BookStart(),
        printer: PretendPrinter = printer(),
    ) = BookViewModel(start, printer, library, savedState, "US")

    /** Its clock follows the test's own. */
    private fun printer() = PretendPrinter(FakeOrderStore(), clock = VirtualClock(dispatcher.scheduler))

    private class FakeSources(
        var sources: List<BookSource>,
    ) : BookSources {
        var wait: CompletableDeferred<Unit>? = null

        override suspend fun all() = sources

        override suspend fun make(source: BookSource): BookDraft {
            wait?.await()
            val items = listOf(BookItem.Words(0, source.title)) + List(6) { BookItem.Picture(it + 1, "photo-${it + 1}") }
            return BookDraft(source.id, source.title, BookCover(source.coverUri), items)
        }
    }
}
