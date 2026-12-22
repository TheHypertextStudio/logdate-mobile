@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.Price
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintRun
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.order.Quote
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.photos.CardPhotos
import app.logdate.feature.print.ui.AddressActions
import app.logdate.feature.print.ui.OrderPage
import app.logdate.feature.print.ui.OrdersContent
import app.logdate.feature.print.ui.OrdersState
import app.logdate.feature.print.ui.OrdersViewModel
import app.logdate.feature.print.ui.PostcardActions
import app.logdate.feature.print.ui.PostcardMailContent
import app.logdate.feature.print.ui.PostcardMailViewModel
import app.logdate.feature.print.ui.PostcardStart
import app.logdate.feature.print.ui.actions
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.cancel
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

/**
 * Draws the postcard screens at the sizes they have to work at, into `build/reports/print`.
 *
 * Set `LOGDATE_SCENE_PHOTOS` to a folder of pictures to use those instead of the sample photo.
 */
@OptIn(ExperimentalTestApi::class)
class PrintScenesTest {
    @Test fun phoneFront() = scene("phone-1-front")

    @Test fun phoneBack() = scene("phone-2-back") { next(1) }

    @Test fun phoneAddress() = scene("phone-3-address") { next(2) }

    @Test fun phoneNewAddress() =
        scene("phone-3-new-address") {
            next(2)
            addPerson()
        }

    @Test fun phoneReview() = scene("phone-4-review") { next(3) }

    @Test fun phoneUnit() = scene("phone-4-unit", to = needsUnit) { next(3).also { pay { pdf } } }

    @Test fun phoneDeclined() =
        scene("phone-4-declined") {
            next(3)
            choosePayment(state.value.paymentMethods.last())
            pay { pdf }
        }

    @Test fun phonePlaced() = scene("phone-5-placed") { next(3).also { pay { pdf } } }

    @Test fun phoneCancelled() =
        scene("phone-5-cancelled", act = {
            onNodeWithText("Cancel order").performClick()
        }) { next(3).also { pay { pdf } } }

    @Test fun phoneFramed() = scene("phone-1-framed", photo = 1) { edit { it.copy(style = FrontStyle.Framed, caption = "Mirror Lake") } }

    @Test fun phonePreview() = scene("phone-preview", act = { onNodeWithContentDescription("Preview").performClick() })

    @Test fun phoneDark() = scene("phone-dark", isDark = true) { next(2) }

    @Test fun phoneLargeText() = scene("phone-large-text", fontScale = 2f) { next(3) }

    @Test fun phoneRightToLeft() = scene("phone-rtl", direction = LayoutDirection.Rtl) { next(2) }

    @Test fun landscapePhone() = scene("landscape-phone", 800, 360) { next(1) }

    @Test fun openFoldable() = scene("open-foldable", 840, 960) { next(2) }

    @Test fun book() = scene("book", 840, 960, posture = FoldablePosture.Book) { next(3) }

    @Test fun tabletop() = scene("tabletop", 840, 960, posture = FoldablePosture.Tabletop) { next(1) }

    @Test fun tablet() = scene("tablet-landscape", 1280, 800) { next(2) }

    @Test fun desktop() = scene("desktop", 1440, 900) { next(3).also { pay { pdf } } }

    private fun PostcardMailViewModel.next(times: Int) = repeat(times) { next() }

    private fun scene(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        isDark: Boolean = false,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
        photo: Int = 0,
        to: MailingAddress = ana,
        act: ComposeUiTest.() -> Unit = {},
        prepare: PostcardMailViewModel.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
        val model =
            PostcardMailViewModel(
                start = PostcardStart(photos[photo % photos.size].uri, card = card(photo).copy(recipients = listOf(to))),
                printer = PretendPrinter(FakeOrderStore()),
                photos = CardPhotos { _, _ -> photos },
                savedState = SavedStateHandle(),
                homeCountry = "US",
            )
        draw(name, posture, width, height, isDark, fontScale, direction, act, {
            model.prepare()
            // The pretend printer takes a moment to answer.
            waitUntil(timeoutMillis = 5_000) { model.state.value.work == null }
        }) { Postcard(model) }
        // Otherwise it goes on watching its orders during the tests after this one.
        model.viewModelScope.cancel()
    }

    @Test fun ordersPhone() = orders("orders-phone")

    @Test fun ordersEmpty() = orders("orders-empty", all = emptyList())

    @Test fun orderOpen() = orders("order-open", open = PrintStatus.Open)

    @Test fun orderReturned() = orders("order-returned", open = PrintStatus.Returned)

    @Test fun orderMailed() = orders("order-mailed", open = PrintStatus.Mailed)

    @Test fun orderArrived() = orders("order-arrived", open = PrintStatus.Arrived)

    @Test fun orderFix() = orders("order-fix", open = PrintStatus.Arrived) { it.copy(page = OrderPage.Fix) }

    @Test fun orderReceipt() = orders("order-receipt", open = PrintStatus.Arrived) { it.copy(page = OrderPage.Receipt) }

    @Test fun orderAddress() = orders("order-address", open = PrintStatus.Open) { it.copy(page = OrderPage.Address, form = ana) }

    @Test fun ordersDark() = orders("orders-dark", isDark = true, fontScale = 2f)

    @Test fun ordersLandscapePhone() = orders("orders-landscape-phone", 800, 360, open = PrintStatus.Open)

    @Test fun ordersFold() = orders("orders-fold", 840, 960, open = PrintStatus.Returned)

    @Test fun ordersBook() = orders("orders-book", 840, 960, FoldablePosture.Book, open = PrintStatus.Open)

    @Test fun ordersTabletop() = orders("orders-tabletop", 840, 960, FoldablePosture.Tabletop, open = PrintStatus.Mailed)

    @Test fun ordersTablet() = orders("orders-tablet", 1280, 800, open = PrintStatus.Arrived)

    @Test fun ordersDesktop() = orders("orders-desktop", 1440, 900, open = PrintStatus.Returned)

    private fun orders(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        isDark: Boolean = false,
        fontScale: Float = 1f,
        all: List<PrintOrder> = sampleOrders,
        open: PrintStatus? = null,
        change: (OrdersState) -> OrdersState = { it },
    ) = runDesktopComposeUiTest(width = width * SCALE, height = height * SCALE) {
        val printer = PretendPrinter(FakeOrderStore())
        val state = change(OrdersState(printer.info, all, all.find { it.status == open }?.id))
        val model = OrdersViewModel(printer)
        draw(name, posture, width, height, isDark, fontScale) { OrdersContent(state, model.actions({}, {})) }
        model.viewModelScope.cancel()
    }

    private fun DesktopComposeUiTest.draw(
        name: String,
        posture: FoldablePosture?,
        width: Int,
        height: Int,
        isDark: Boolean,
        fontScale: Float,
        direction: LayoutDirection = LayoutDirection.Ltr,
        act: ComposeUiTest.() -> Unit = {},
        prepare: () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(SCALE.toFloat(), fontScale),
                LocalLayoutDirection provides direction,
            ) {
                provideFoldableLayoutInfo(foldInfo(posture, width, height)) {
                    LogDateTheme(dynamicColor = false, darkTheme = isDark, content = content)
                }
            }
        }
        settle()
        prepare()
        settle()
        act()
        settle()
        save(name)
    }

    @Composable
    private fun Postcard(model: PostcardMailViewModel) {
        val state by model.state.collectAsState()
        PostcardMailContent(
            state = state,
            photo = rememberCardPhoto(state.draft.photoUri),
            sample = rememberPhotoSample(state.draft.photoUri),
            actions =
                PostcardActions(
                    onBack = { model.back() },
                    onClose = {},
                    onNext = model::next,
                    onEdit = model::edit,
                    onChoosePhoto = model::choosePhoto,
                    addresses =
                        AddressActions(
                            model::togglePerson,
                            model::addPerson,
                            {},
                            model::editForm,
                            { model.addFromForm() },
                            model::closeForm,
                        ),
                    onAnswerUnit = model::answerUnit,
                    onChangePayment = model::changePayment,
                    onChoosePayment = model::choosePayment,
                    onPay = {},
                    onSaveFile = {},
                    onCancelOrder = model::cancelOrder,
                ),
        )
    }

    private fun DesktopComposeUiTest.save(name: String) {
        val output = File("build/reports/print/$name.png")
        output.parentFile.mkdirs()
        output.writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }

    /** Pictures load on other threads, which the test clock doesn't wait for. */
    private fun DesktopComposeUiTest.settle() {
        waitForIdle()
        Thread.sleep(500)
        waitForIdle()
    }

    private companion object {
        const val SCALE = 2
        val pdf = "%PDF-1.4".encodeToByteArray()
        val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")
        val needsUnit = MailingAddress("Grandma", "402 Vine Road", "", "Ojai", "CA", "00001", "US")

        val photos: List<CardPhoto> =
            (
                System.getenv("LOGDATE_SCENE_PHOTOS")?.let { File(it).listFiles().orEmpty().sorted() }
                    ?: listOf(File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile)
            ).map { CardPhoto(it.toURI().toString()) }

        fun card(photo: Int) =
            PostcardDraft(
                photos[photo % photos.size].uri,
                message = "We stayed until dark and had to carry the pug home.\n\nCome visit this summer!",
            )

        val sampleOrders: List<PrintOrder> =
            listOf(
                Triple(
                    PrintStatus.Returned,
                    ana.copy(name = "Theo Park", line1 = "77 Hudson Street", city = "New York", region = "NY", postalCode = "10013"),
                    14,
                ),
                Triple(PrintStatus.Open, ana, 0),
                Triple(PrintStatus.Mailed, needsUnit, 6),
                Triple(PrintStatus.Arrived, ana.copy(name = "Aoife Byrne"), 30),
            ).mapIndexed { index, (status, person, daysAgo) ->
                val placed = Clock.System.now() - daysAgo.days
                val day = placed.toLocalDateTime(TimeZone.currentSystemDefault()).date
                PrintOrder(
                    id = Uuid.random(),
                    number = "LD-20${40 - index}",
                    recipient = person,
                    card = card(listOf(1, 0, 2, 3)[index]).copy(recipients = listOf(person)),
                    quote = Quote(Price(200), Price(16)),
                    payment = PaymentMethod("test", "Test card 1", ""),
                    status = status,
                    run =
                        PrintRun(
                            placed,
                            placed + 1.hours,
                            day.plus(1, DateTimeUnit.DAY),
                            day.plus(6, DateTimeUnit.DAY),
                            day.plus(8, DateTimeUnit.DAY),
                            false,
                        ),
                    returnedAt = Clock.System.now().takeIf { status == PrintStatus.Returned },
                )
            }

        fun foldInfo(
            posture: FoldablePosture?,
            width: Int,
            height: Int,
        ): FoldableLayoutInfo {
            if (posture == null) return FoldableLayoutInfo()
            val isBook = posture == FoldablePosture.Book
            val bounds =
                if (isBook) {
                    FoldableHingeBounds((width / 2).dp, 0.dp, (width / 2).dp, height.dp, 0.dp, height.dp)
                } else {
                    FoldableHingeBounds(0.dp, (height / 2).dp, width.dp, (height / 2).dp, width.dp, 0.dp)
                }
            return FoldableLayoutInfo(
                isFoldable = true,
                posture = posture,
                hinge =
                    FoldableHingeInfo(
                        orientation = if (isBook) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                        state = FoldableHingeState.HalfOpened,
                        occlusionType = FoldableOcclusionType.None,
                        bounds = bounds,
                        isSeparating = true,
                    ),
            )
        }
    }
}
