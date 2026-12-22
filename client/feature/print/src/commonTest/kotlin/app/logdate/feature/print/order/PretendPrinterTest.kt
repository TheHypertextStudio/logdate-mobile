package app.logdate.feature.print.order

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.card.PostcardDraft
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class PretendPrinterTest {
    private val store = FakeOrderStore()
    private val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
    private val aoife = MailingAddress("Aoife Byrne", "4 Quay Road", "", "Galway", "", "", "IE")

    @Test
    fun priceAndTaxFollowWhereEachCardGoes() =
        runTest {
            val quote = printer().quote(card(), listOf(ana, aoife, ana.copy(region = "NY")))

            assertEquals("7.50", quote.items.amount)
            assertEquals("0.16", quote.tax.amount)
            assertEquals("7.66", quote.total.amount)
        }

    @Test
    fun aBookCostsMoreWithEveryPageOverForty() =
        runTest {
            assertEquals("39.00", printer().quote(book(pages = 40), listOf(ana)).items.amount)
            assertEquals("44.00", printer().quote(book(pages = 50), listOf(ana)).items.amount)
            assertEquals("51.00", printer().quote(book(pages = 40), listOf(aoife)).items.amount)
        }

    @Test
    fun anOrderMovesFromOpenToArrived() =
        runTest {
            val printer = printer()
            val placed = printer.accept(request()).single()

            // Placed on a Friday afternoon, so it isn't mailed over the weekend.
            assertEquals(PrintStatus.Open, placed.status)
            assertEquals(LocalDate(2026, 12, 21), placed.run.mailsOn)
            assertEquals(LocalDate(2026, 12, 26), placed.run.arrivesFrom)

            advanceTimeBy(1.hours)
            assertEquals(PrintStatus.Printing, printer.only().status)
            advanceTimeBy(3.days)
            assertEquals(PrintStatus.Mailed, printer.only().status)
            advanceTimeBy(8.days)
            assertEquals(PrintStatus.Arrived, printer.only().status)
        }

    @Test
    fun aCardToSeveralPeopleIsOneOrderEach() =
        runTest {
            val printer = printer()

            val orders = printer.accept(request(listOf(ana, aoife)))

            assertEquals(listOf(ana, aoife), orders.map { it.recipient })
            assertTrue(printer.cancel(orders.first().id))
            assertEquals(listOf(PrintStatus.Open, PrintStatus.Cancelled), printer.observeOrders().first().map { it.status })
        }

    @Test
    fun anOrderCanBeCancelledOrChangedOnlyBeforeItPrints() =
        runTest {
            val printer = printer()
            val (early, late) = printer.accept(request(listOf(ana, aoife)))

            assertTrue(printer.changeAddress(early.id, ana.copy(line2 = "4B")))
            assertTrue(printer.cancel(early.id))
            assertFalse(printer.cancel(early.id), "It is already cancelled")

            advanceTimeBy(1.hours + 1.minutes)
            assertFalse(printer.cancel(late.id))
            assertFalse(printer.changeAddress(late.id, ana))
            assertFalse(printer.cancel(Uuid.random()))
        }

    @Test
    fun aReturnedCardCanBeMailedAgainSomewhereElse() =
        runTest {
            val printer = printer()
            val placed = printer.accept(request(listOf(ana.copy(postalCode = PretendZip.RETURNED)))).single()

            advanceTimeBy(1.minutes)
            assertEquals(PrintStatus.Returned, printer.only().status)
            assertNotNull(printer.only().returnedAt)

            assertTrue(printer.changeAddress(placed.id, ana))
            val again = printer.only()
            assertEquals(PrintStatus.Printing, again.status)
            assertTrue(again.run.isAgain)
            assertEquals(ana, again.recipient)
        }

    @Test
    fun aCardThatCameOutWrongCanBeReprintedOrPaidBack() =
        runTest {
            val printer = printer()
            val quick = ana.copy(postalCode = PretendZip.ARRIVES)
            val (first, second) = printer.accept(request(listOf(quick, quick.copy(name = "Theo Park"))))
            assertFalse(printer.refund(first.id), "It hasn't arrived")

            advanceTimeBy(1.minutes)
            assertTrue(printer.refund(first.id))
            assertTrue(printer.printAgain(second.id))

            assertEquals(listOf(PrintStatus.Printing, PrintStatus.Refunded), printer.observeOrders().first().map { it.status })
        }

    @Test
    fun sendingTheSameOrderTwicePrintsItOnce() =
        runTest {
            val printer = printer()
            val request = request()

            assertEquals(printer.accept(request).map { it.id }, printer.accept(request).map { it.id })
            assertEquals(1, printer.observeOrders().first().size)
        }

    @Test
    fun refusedOrdersSayWhyAndKeepNothing() =
        runTest {
            val printer = printer()
            val nowhere = ana.copy(postalCode = PretendZip.UNKNOWN)
            val flats = ana.copy(postalCode = PretendZip.NEEDS_UNIT)

            assertEquals(SubmitResult.UnknownAddress(nowhere), printer.submit(request(listOf(aoife, nowhere))))
            assertEquals(SubmitResult.NeedsUnit(flats), printer.submit(request(listOf(flats))))
            assertEquals(SubmitResult.Declined, printer.submit(request(payment = printer.paymentMethods.last())))
            assertEquals(SubmitResult.Failed, printer.submit(request(file = "not a pdf")))
            assertEquals(emptyList(), printer.observeOrders().first())

            assertIs<SubmitResult.Accepted>(printer.submit(request(listOf(flats.copy(line2 = "4B")))))
            assertIs<SubmitResult.Accepted>(printer.submit(request(listOf(flats.copy(hasNoUnit = true)))))
        }

    @Test
    fun ordersAreStillThereAfterTheAppIsClosed() =
        runTest {
            val placed = printer().accept(request())

            assertEquals(placed, printer().observeOrders().first())
        }

    @Test
    fun oneBrokenOrderDoesNotLoseTheOthers() =
        runTest {
            printer().accept(request())
            store.saved = "{broken\n" + store.saved

            assertEquals(1, printer().observeOrders().first().size)
        }

    @Test
    fun cardsOrderedBeforeThereWasAnythingElseAreStillRead() =
        runTest {
            printer().accept(request())
            val saved = assertNotNull(store.saved)
            store.saved = saved.replace(Regex(""""item":\{"type":"postcard","card":(\{[^}]*\})\}"""), """"card":$1""")

            assertTrue(""""item"""" !in store.saved.orEmpty())
            assertEquals(card("The lake was warm."), printer().only().item)
        }

    @Test
    fun storedOrdersStaySmall() =
        runTest {
            val printer = printer()
            repeat(PretendOrderCodec.MAX_ORDERS + 5) { printer.accept(request(message = "é".repeat(PostcardDraft.MESSAGE_MAX))) }

            val saved = assertNotNull(store.saved)
            assertTrue(saved.encodeToByteArray().size <= PretendOrderCodec.MAX_BYTES)
            assertTrue(PretendOrderCodec.decode(saved).size in 10..PretendOrderCodec.MAX_ORDERS)
        }

    @Test
    fun aBookTooLargeToKeepDoesNotPushOutTheOthers() =
        runTest {
            val printer = printer()
            printer.accept(request())
            printer.accept(request(item = book(pages = 80, text = "あ".repeat(BookDraft.TEXT_MAX))))

            assertEquals(card("The lake was warm."), PretendOrderCodec.decode(assertNotNull(store.saved)).single().item)
        }

    private fun book(
        pages: Int,
        text: String = "",
    ) = PrintedItem.Book(BookDraft(title = "2026", items = List(pages) { BookItem.Words(it, text = text) }))

    private fun card(message: String = "") = PrintedItem.Postcard(PostcardDraft("file:///lake.jpg", message = message))

    private fun request(
        recipients: List<MailingAddress> = listOf(ana),
        file: String = "%PDF-1.4 test",
        message: String = "The lake was warm.",
        payment: PaymentMethod = PaymentMethod("test-accepted", "Test card", ""),
        item: PrintedItem = card(message),
    ) = PrintRequest(
        id = Uuid.random(),
        item = item,
        file = file.encodeToByteArray(),
        recipients = recipients,
        payment = payment,
    )

    private suspend fun PretendPrinter.accept(request: PrintRequest): List<PrintOrder> =
        assertIs<SubmitResult.Accepted>(submit(request)).orders

    private suspend fun PretendPrinter.only(): PrintOrder = observeOrders().first().single()

    /** A printer whose clock follows the test's own, starting on a Friday afternoon. */
    private fun TestScope.printer() =
        PretendPrinter(
            store = store,
            clock = VirtualClock(testScheduler),
            timeZone = { TimeZone.UTC },
        )
}
