package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintRequest
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.order.SubmitResult
import app.logdate.feature.print.order.VirtualClock
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.photos.CardPhotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class PostcardMailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val savedState = SavedStateHandle()
    private val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
    private val aoife = MailingAddress("Aoife Byrne", "4 Quay Road", "", "Galway", "", "", "IE")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theStepsRunInOrderAndBackUndoesThem() {
        val model = model()

        model.next()
        model.next()
        assertEquals(PrintStep.Address, model.step)
        assertTrue(model.back())
        assertTrue(model.back())
        assertEquals(PrintStep.Front, model.step)
        assertFalse(model.back(), "Nothing comes before the front, so the screen closes")
    }

    @Test
    fun anUnfinishedAddressStopsTheCard() {
        val model = model().atAddress()
        assertFalse(model.state.value.canGoOn, "Nobody is picked and nothing is typed")
        model.editForm(ana.copy(city = ""))

        model.next()

        assertEquals(PrintStep.Address, model.step)
        assertTrue(model.state.value.showsFormProblems)
    }

    @Test
    fun severalPeopleCanGetTheSameCard() {
        val model = model().atAddress()
        model.editForm(ana)
        assertTrue(model.addFromForm())
        model.addPerson()
        model.editForm(aoife)

        model.next()

        assertEquals(PrintStep.Review, model.step)
        assertEquals(listOf(ana, aoife), model.state.value.recipients)
        assertEquals("5.50", model.state.value.quote.total.amount)
    }

    @Test
    fun theAddressCanBeChangedFromTheReview() {
        val model = model().atReview()

        model.changeAddress()
        assertEquals(PrintStep.Address, model.step)
        model.togglePerson(ana)
        model.addPerson()
        model.editForm(aoife)
        model.next()

        assertEquals(PrintStep.Review, model.step)
        assertEquals(listOf(aoife), model.state.value.recipients)
    }

    @Test
    fun anEmptyExtraFormDoesNotBlockTheCard() {
        val model = model().atAddress()
        model.editForm(ana)
        model.addFromForm()
        model.addPerson()

        model.next()

        assertEquals(PrintStep.Review, model.step)
    }

    @Test
    fun someoneTakenOffTheCardCanStillBePicked() {
        val model = model().atAddress()
        model.editForm(ana)
        model.addFromForm()

        model.togglePerson(ana)
        assertEquals(emptyList(), model.state.value.recipients)
        assertEquals(listOf(ana), model.state.value.people)

        model.togglePerson(ana)
        assertEquals(listOf(ana), model.state.value.recipients)
    }

    @Test
    fun peopleFromEarlierCardsCanBePicked() =
        runTest(dispatcher) {
            val printer = pretendPrinter()
            model(printer).atReview().pay { file }
            advanceTimeBy(5.seconds)

            val next = model(printer)
            advanceTimeBy(1.seconds)

            assertEquals(listOf(ana), next.state.value.people)
            assertEquals(emptyList(), next.state.value.recipients)
        }

    @Test
    fun aContactIsTidiedAndLeftForThePersonToCheck() {
        val model = model().atAddress()

        model.useContact(ana.copy(region = "Oregon", countryCode = ""))

        assertEquals(ana, model.state.value.form)
        assertEquals(PrintStep.Address, model.step)
        model.useContact(null)
        assertEquals(PrintNotice.NoContact, model.state.value.notice)
    }

    @Test
    fun anotherPictureStartsUnmovedAndKeepsTheWords() =
        runTest(dispatcher) {
            val model = model()
            model.edit { it.copy(caption = "Lake", placement = PhotoPlacement(zoom = 2f)) }
            advanceTimeBy(1.seconds)

            model.choosePhoto(
                model.photos.value
                    .last(),
            )

            val draft = model.state.value.draft
            assertEquals("file:///boat.jpg", draft.photoUri)
            assertEquals(PhotoPlacement(), draft.placement)
            assertEquals("Lake", draft.caption)
        }

    @Test
    fun nothingIsDrawnOrSentBeforePay() =
        runTest(dispatcher) {
            val printer = RecordingPrinter()
            val model = model(printer).atReview()
            advanceTimeBy(5.seconds)

            assertEquals(emptyList(), printer.requests)

            model.pay { file }
            model.pay { file }
            advanceTimeBy(5.seconds)

            assertEquals(1, printer.requests.size, "A second tap while paying does nothing")
        }

    @Test
    fun aPlacedCardCanBeCancelled() =
        runTest(dispatcher) {
            val model = model().atReview()

            model.pay { file }
            advanceTimeBy(5.seconds)

            assertEquals(PrintStep.Placed, model.step)
            assertEquals(
                PrintStatus.Open,
                model.state.value.orders
                    .single()
                    .status,
            )

            model.cancelOrder()
            advanceTimeBy(5.seconds)
            assertEquals(
                PrintStatus.Cancelled,
                model.state.value.orders
                    .single()
                    .status,
            )
        }

    @Test
    fun anAddressThePrinterRefusesComesBackIntoTheForm() =
        runTest(dispatcher) {
            val nowhere = ana.copy(postalCode = "00000")
            val model = model().atReview(nowhere)

            model.pay { file }
            advanceTimeBy(5.seconds)

            assertEquals(PrintStep.Address, model.step)
            assertEquals(nowhere, model.state.value.form)
            assertEquals(PrintNotice.UnknownAddress("Ana"), model.state.value.notice)
            assertEquals(emptyList(), model.state.value.recipients)
        }

    @Test
    fun theCardWaitsForAUnitNumber() =
        runTest(dispatcher) {
            val flats = ana.copy(postalCode = "00001")
            val model = model().atReview(flats)

            model.pay { file }
            advanceTimeBy(5.seconds)
            assertEquals(PrintNotice.NeedsUnit(flats), model.state.value.notice)
            assertFalse(model.state.value.canPay)

            model.answerUnit("4B")
            assertEquals(
                "4B",
                model.state.value.recipients
                    .single()
                    .line2,
            )
            model.pay { file }
            advanceTimeBy(5.seconds)
            assertEquals(PrintStep.Placed, model.step)
        }

    @Test
    fun aHomeWithoutAUnitNumberIsAcceptedAsItIs() =
        runTest(dispatcher) {
            val model = model().atReview(ana.copy(postalCode = "00001"))
            model.pay { file }
            advanceTimeBy(5.seconds)

            model.answerUnit(null)
            model.pay { file }
            advanceTimeBy(5.seconds)

            assertEquals(PrintStep.Placed, model.step)
        }

    @Test
    fun aDeclinedCardAsksForAnother() =
        runTest(dispatcher) {
            val model = model().atReview()
            val (works, declines) = model.state.value.paymentMethods
            model.choosePayment(declines)

            model.pay { file }
            advanceTimeBy(5.seconds)
            assertEquals(PrintNotice.Declined(declines), model.state.value.notice)
            assertTrue(model.state.value.isChoosingPayment)
            assertFalse(model.state.value.canPay)

            model.choosePayment(works)
            model.pay { file }
            advanceTimeBy(5.seconds)
            assertEquals(PrintStep.Placed, model.step)
        }

    @Test
    fun tryingAgainAfterAFailureUsesTheSameOrder() =
        runTest(dispatcher) {
            val printer = RecordingPrinter(SubmitResult.Failed)
            val model = model(printer).atReview()

            model.pay { file }
            advanceTimeBy(5.seconds)
            assertEquals(PrintNotice.NotSent, model.state.value.notice)
            model.pay { file }
            advanceTimeBy(5.seconds)

            assertEquals(
                1,
                printer.requests
                    .map(PrintRequest::id)
                    .toSet()
                    .size,
            )
            assertEquals(2, printer.requests.size)
        }

    @Test
    fun aPhotoThatCannotBeDrawnSendsNothing() =
        runTest(dispatcher) {
            val printer = RecordingPrinter()
            val model = model(printer).atReview()

            model.pay { null }
            advanceTimeBy(5.seconds)

            assertEquals(emptyList(), printer.requests)
            assertEquals(PrintNotice.NotSent, model.state.value.notice)
        }

    @Test
    fun savingReportsWhetherTheFileWasWritten() =
        runTest(dispatcher) {
            val model = model().atReview()

            model.save({ file }) { false }
            advanceTimeBy(1.seconds)
            assertEquals(PrintNotice.NotSaved, model.state.value.notice)

            model.save({ file }) { it.contentEquals(file) }
            advanceTimeBy(1.seconds)
            assertEquals(PrintNotice.Saved, model.state.value.notice)
        }

    @Test
    fun anUnfinishedCardComesBackAfterTheAppIsClosed() {
        val model = model().atAddress()
        model.edit { it.copy(message = "The lake was warmer than it looked.") }
        model.editForm(ana.copy(line1 = "18 Al"))

        val restored = model()

        assertEquals(model.state.value, restored.state.value)
    }

    @Test
    fun aPlacedCardLeavesNoDraftBehind() =
        runTest(dispatcher) {
            val model = model().atReview()

            model.pay { file }
            advanceTimeBy(5.seconds)

            assertTrue(savedState.keys().isEmpty())
        }

    @Test
    fun sendingAgainStartsFromTheCardThatWasSent() {
        val sent = PostcardDraft("file:///lake.jpg", message = "Come visit")
        val start = PostcardStart(sent.photoUri, card = sent, to = ana)

        val model = PostcardMailViewModel(start, pretendPrinter(), photos, savedState, homeCountry = "US")

        assertEquals(sent, model.state.value.draft)
        assertEquals(listOf(ana), model.state.value.recipients)
    }

    private val file = "%PDF-1.4 test".encodeToByteArray()

    private val PostcardMailViewModel.step get() = state.value.step

    private val photos = CardPhotos { uri, _ -> listOf(CardPhoto(uri), CardPhoto("file:///boat.jpg")) }

    private fun pretendPrinter() = PretendPrinter(FakeOrderStore(), VirtualClock(dispatcher.scheduler))

    private fun model(printer: PrintProvider = pretendPrinter()) =
        PostcardMailViewModel(PostcardStart("file:///lake.jpg"), printer, photos, savedState, homeCountry = "US")

    private fun PostcardMailViewModel.atAddress() =
        apply {
            next()
            next()
        }

    private fun PostcardMailViewModel.atReview(address: MailingAddress = ana) =
        atAddress().apply {
            editForm(address)
            next()
        }

    private inner class RecordingPrinter(
        private val answer: SubmitResult? = null,
        private val pretend: PretendPrinter = pretendPrinter(),
    ) : PrintProvider by pretend {
        val requests = mutableListOf<PrintRequest>()

        override suspend fun submit(request: PrintRequest): SubmitResult {
            requests += request
            return answer ?: pretend.submit(request)
        }
    }
}
