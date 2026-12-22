package app.logdate.feature.print.ui

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.PretendZip
import app.logdate.feature.print.order.PrintRequest
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.order.VirtualClock
import app.logdate.feature.print.product.PrintProducts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class OrdersViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun anOpenOrderCanBeCancelled() =
        runTest(dispatcher) {
            val model = modelWith(ana)

            model.cancel()
            runCurrent()

            assertEquals(PrintStatus.Cancelled, model.order.status)
            assertFalse(model.state.value.isBusy)
        }

    @Test
    fun cancellingTooLateSaysSoAndKeepsTheOrder() =
        runTest(dispatcher) {
            val model = modelWith(ana)
            advanceTimeBy(2.hours)

            model.cancel()
            runCurrent()

            assertTrue(model.state.value.isStale)
            assertEquals(PrintStatus.Printing, model.order.status)
        }

    @Test
    fun anOpenOrderGoesToItsNewAddress() =
        runTest(dispatcher) {
            val model = modelWith(ana)

            model.showAddress()
            model.editForm(ana.copy(line1 = "4 Vine Road"))
            model.saveAddress()
            runCurrent()

            assertEquals("4 Vine Road", model.order.recipient.line1)
            assertEquals(OrderPage.Overview, model.state.value.page)
        }

    @Test
    fun anUnfinishedAddressIsNotSaved() =
        runTest(dispatcher) {
            val model = modelWith(ana)

            model.showAddress()
            model.editForm(ana.copy(line1 = ""))
            model.saveAddress()
            runCurrent()

            assertTrue(model.state.value.showsFormProblems)
            assertEquals(OrderPage.Address, model.state.value.page)
            assertEquals(ana, model.order.recipient)
        }

    @Test
    fun aReturnedCardWaitsForMailAgainBeforeItGoesOut() =
        runTest(dispatcher) {
            val model = modelWith(ana.copy(postalCode = PretendZip.RETURNED))
            advanceTimeBy(2.minutes)
            runCurrent()
            assertEquals(PrintStatus.Returned, model.order.status)

            model.showAddress()
            model.editForm(ana)
            model.saveAddress()
            runCurrent()
            assertEquals(PrintStatus.Returned, model.order.status, "Saving the address doesn't mail anything")
            assertEquals(ana, model.state.value.corrected)

            model.mailAgain()
            runCurrent()
            assertEquals(ana, model.order.recipient)
            assertTrue(model.order.run.isAgain)
            assertNull(model.state.value.corrected)
        }

    @Test
    fun aProblemEndsInTheChosenFix() =
        runTest(dispatcher) {
            val model = modelWith(ana.copy(postalCode = PretendZip.ARRIVES))
            advanceTimeBy(2.minutes)
            runCurrent()

            model.showProblem()
            model.showFix()
            assertEquals(OrderPage.Problem, model.state.value.page, "A problem has to be picked first")
            model.chooseProblem(OrderProblem.Damaged)
            model.showFix()
            model.chooseFix(OrderFix.Refund)
            model.applyFix()
            runCurrent()

            assertEquals(PrintStatus.Refunded, model.order.status)
        }

    @Test
    fun backLeavesOnePageAtATime() =
        runTest(dispatcher) {
            val model = modelWith(ana)

            model.open(model.order)
            model.showReceipt()
            assertTrue(model.back())
            assertEquals(OrderPage.Overview, model.state.value.page)
            assertTrue(model.back())
            assertNull(model.state.value.open)
            assertFalse(model.back(), "The list is the last page, so the screen closes")
        }

    private val OrdersViewModel.order get() = checkNotNull(state.value.openOrNewest)

    private suspend fun TestScope.modelWith(recipient: MailingAddress): OrdersViewModel {
        val printer =
            PretendPrinter(
                store = FakeOrderStore(),
                clock = VirtualClock(testScheduler),
                timeZone = { TimeZone.UTC },
            )
        val card = PostcardDraft("file:///lake.jpg", recipients = listOf(recipient))
        printer.submit(
            PrintRequest(Uuid.random(), PrintProducts.Postcard, "%PDF-1.4".encodeToByteArray(), card, printer.paymentMethods.first()),
        )
        return OrdersViewModel(printer).also { runCurrent() }
    }
}
