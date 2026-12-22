package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.order.VirtualClock
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.feature.print.stickers.StickerSize
import app.logdate.feature.print.stickers.forSheet
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class StickerSheetViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val savedState = SavedStateHandle()
    private val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
    private val mug = sticker("Mug")
    private val bike = sticker("Bike")
    private val stickers = MutableStateFlow(listOf(mug, bike))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun anEmptySheetCannotBeOrdered() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            assertFalse(model.state.value.canGoOn)

            model.next()
            assertEquals(PrintStep.Sheet, model.state.value.step)

            model.add(mug.forSheet())
            model.next()
            assertEquals(PrintStep.Address, model.state.value.step)
        }

    @Test
    fun itOpensWithTheStickerThatWasJustMadeOnce() =
        runTest(dispatcher) {
            val model = model(StickerSheetStart(sticker = bike.id))
            runCurrent()
            assertEquals(listOf(bike.id), model.items())

            model.fill()
            val restored = model(StickerSheetStart(sticker = bike.id))
            runCurrent()

            assertEquals(model.state.value.draft, restored.state.value.draft, "It is already on the sheet that was kept")
        }

    @Test
    fun aStickerMadeFromHereLandsOnTheSheet() =
        runTest(dispatcher) {
            val model = model()
            runCurrent()
            val later = sticker("Lighthouse")

            stickers.value = listOf(later) + stickers.value
            runCurrent()
            assertEquals(emptyList(), model.items(), "Nobody asked for this one")

            model.expectNew()
            val new = sticker("Cake")
            stickers.value = listOf(new) + stickers.value
            runCurrent()
            assertEquals(listOf(new.id), model.items())
        }

    @Test
    fun aStickerThatIsStillDownloadingIsNotOffered() =
        runTest(dispatcher) {
            stickers.value = listOf(mug, sticker("Bike", "https://media.example/bike.webp"))
            val model = model()
            runCurrent()

            assertEquals(
                listOf("Mug"),
                model.table.value.stickers
                    ?.map { it.name },
            )
        }

    @Test
    fun aStickerOnTheSheetCanBeChangedAndTakenAway() =
        runTest(dispatcher) {
            val model = model()
            model.add(mug.forSheet())
            model.select(
                model.state.value.draft.items
                    .single()
                    .id,
            )

            model.resize(StickerSize.Large)
            model.addAnother()
            assertEquals(
                listOf(StickerSize.Large, StickerSize.Large),
                model.state.value.draft.items
                    .map { it.size },
            )

            model.remove()
            assertEquals(1, model.items().size)
            assertNull(model.table.value.selected)
        }

    @Test
    fun theSheetWithTheNewStickerIsShownAndThePriceFollows() =
        runTest(dispatcher) {
            val model = model(StickerSheetStart(to = ana))
            model.add(mug.forSheet())
            assertEquals("12.00", model.state.value.quote.total.amount)

            model.fill()
            model.add(mug.forSheet())

            assertEquals(1, model.table.value.page)
            assertEquals("20.00", model.state.value.quote.total.amount)
            model.showPage(5)
            assertEquals(1, model.table.value.page)
        }

    @Test
    fun anOrderedSheetIsKeptWithItsStickers() =
        runTest(dispatcher) {
            val printer = printer()
            val model = model(StickerSheetStart(to = ana), printer)
            model.add(mug.forSheet())
            repeat(2) { model.next() }

            model.pay { "%PDF-1.4".encodeToByteArray() }
            advanceTimeBy(5.seconds)

            assertEquals(PrintStep.Placed, model.state.value.step)
            val ordered =
                model.state.value.orders
                    .single()
                    .item
            assertEquals(PrintedItem.Stickers(StickerSheetDraft().add(mug.forSheet())), ordered)
        }

    private fun StickerSheetViewModel.items() =
        state.value.draft.items
            .map { it.sticker }

    private fun printer() = PretendPrinter(FakeOrderStore(), VirtualClock(dispatcher.scheduler))

    private fun model(
        start: StickerSheetStart = StickerSheetStart(),
        printer: PretendPrinter = printer(),
    ) = StickerSheetViewModel(start, printer, FakeStickers(stickers), savedState, homeCountry = "US")

    private fun sticker(
        name: String,
        uri: String = "logdate-media://stickers/$name.webp",
    ) = Sticker(
        id = Uuid.random(),
        kind = StickerKind.entries.first(),
        artwork = StickerArtwork(uri, "", 400, 300),
        maskUri = null,
        source = StickerSource.Cutout(mediaRef = uri, engine = "manual"),
        sourceCapturedAt = null,
        sourcePlace = null,
        favorite = false,
        style = StickerStyle.Default,
        label = name,
        description = null,
        createdAt = Instant.fromEpochSeconds(0),
        updatedAt = Instant.fromEpochSeconds(0),
        syncVersion = 0,
    )

    private class FakeStickers(
        private val all: Flow<List<Sticker>>,
    ) : StickerRepository {
        override fun observeStickers(): Flow<List<Sticker>> = all

        override suspend fun createSticker(sticker: NewSticker): Sticker = error("Not used")

        override suspend fun discardUnsavedFiles(uris: Collection<String>) = error("Not used")

        override suspend fun replaceSourceMedia(
            id: Uuid,
            mediaRef: String,
        ): Sticker? = error("Not used")
    }
}
