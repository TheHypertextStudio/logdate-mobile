@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.client.repository.stickers.NewSticker
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.stickers.StickerSize
import app.logdate.feature.print.stickers.forSheet
import app.logdate.feature.print.stickers.rememberCutStickers
import app.logdate.feature.print.ui.OrdersContent
import app.logdate.feature.print.ui.OrdersViewModel
import app.logdate.feature.print.ui.StickerSheetContent
import app.logdate.feature.print.ui.StickerSheetStart
import app.logdate.feature.print.ui.StickerSheetViewModel
import app.logdate.feature.print.ui.actions
import app.logdate.feature.print.ui.flowActions
import app.logdate.feature.print.ui.sheetActions
import app.logdate.shared.model.stickers.Sticker
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerKind
import app.logdate.shared.model.stickers.StickerSource
import app.logdate.shared.model.stickers.StickerStyle
import app.logdate.ui.foldable.FoldablePosture
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * Draws the sticker sheet screens at the sizes they have to work at, into `build/reports/print`.
 *
 * Set `LOGDATE_SCENE_STICKERS` to a folder of cut out PNG pictures to use those instead of the sample one.
 */
@OptIn(ExperimentalTestApi::class)
class StickerSheetScenesTest {
    @Test fun phone() = scene("sheet-phone") { place() }

    @Test fun phoneEmpty() = scene("sheet-phone-empty")

    @Test fun phoneNoStickers() = scene("sheet-phone-no-stickers", all = emptyList())

    @Test fun phoneSelected() =
        scene("sheet-phone-selected") {
            place()
            select(1)
        }

    @Test fun phoneAddress() = scene("sheet-phone-address") { place().also { next() } }

    @Test fun phoneReview() = scene("sheet-phone-review") { review() }

    @Test fun phonePlaced() = scene("sheet-phone-placed") { review().also { pay { pdf } } }

    @Test fun phoneTwoSheets() =
        scene("sheet-phone-two") {
            fill()
            all().take(2).forEach { add(it.forSheet()) }
        }

    @Test fun phonePreview() = scene("sheet-phone-preview", act = { onNodeWithContentDescription("Preview").performClick() }) { fill() }

    @Test fun phonePeeling() =
        scene("sheet-phone-peeling", act = {
            onNodeWithContentDescription("Preview").performClick()
            waitForIdle()
            // The sheet behind the preview has it too.
            onAllNodesWithContentDescription(stickers[0].label.orEmpty()).onLast().performTouchInput {
                down(bottomRight - percentOffset(0.2f, 0.2f))
                repeat(10) { moveBy(percentOffset(-0.09f, -0.06f)) }
            }
        }) { place() }

    @Test fun phoneDark() = scene("sheet-phone-dark", isDark = true) { place() }

    @Test fun phoneLargeText() =
        scene("sheet-phone-large-text", fontScale = 2f) {
            place()
            select(1)
        }

    @Test fun phoneRightToLeft() = scene("sheet-phone-rtl", direction = LayoutDirection.Rtl) { place() }

    @Test fun landscapePhone() = scene("sheet-landscape-phone", 800, 360) { place() }

    @Test fun openFoldable() = scene("sheet-open-foldable", 840, 960) { fill() }

    @Test fun book() = scene("sheet-book", 840, 960, posture = FoldablePosture.Book) { place() }

    @Test fun tabletop() = scene("sheet-tabletop", 840, 960, posture = FoldablePosture.Tabletop) { fill() }

    @Test fun tablet() =
        scene("sheet-tablet-landscape", 1280, 800) {
            fill()
            select(2)
        }

    @Test fun desktop() = scene("sheet-desktop", 1440, 900) { review() }

    @Test fun orders() =
        runDesktopComposeUiTest(width = 400 * SCENE_SCALE, height = 860 * SCENE_SCALE) {
            val printer = PretendPrinter(FakeOrderStore())
            val sheet = StickerSheetViewModel(StickerSheetStart(to = ana), printer, FakeStickers(stickers), SavedStateHandle(), "US")
            val orders = OrdersViewModel(printer)
            draw("sheet-orders", null, 400, 860, isDark = false, fontScale = 1f, prepare = {
                sheet.place()
                repeat(2) { sheet.next() }
                sheet.pay { pdf }
                waitUntil(timeoutMillis = 5_000) { sheet.state.value.work == null }
            }) {
                val state by orders.state.collectAsState()
                OrdersContent(state, orders.actions({}, {}, {}, {}))
            }
            sheet.viewModelScope.cancel()
            orders.viewModelScope.cancel()
        }

    private fun StickerSheetViewModel.place() {
        listOf(StickerSize.Large, StickerSize.Medium, StickerSize.Medium, StickerSize.Small).forEachIndexed { index, size ->
            add(stickers[index % stickers.size].forSheet())
            select(
                state.value.draft.items
                    .last()
                    .id,
            )
            resize(size)
        }
        select(null)
    }

    private fun StickerSheetViewModel.review() {
        fill()
        repeat(2) { next() }
    }

    private fun all() = stickers

    private fun scene(
        name: String,
        width: Int = 400,
        height: Int = 860,
        posture: FoldablePosture? = null,
        isDark: Boolean = false,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
        all: List<Sticker> = stickers,
        act: ComposeUiTest.() -> Unit = {},
        prepare: StickerSheetViewModel.() -> Unit = {},
    ) = runDesktopComposeUiTest(width = width * SCENE_SCALE, height = height * SCENE_SCALE) {
        val model =
            StickerSheetViewModel(
                start = StickerSheetStart(to = ana),
                printer = PretendPrinter(FakeOrderStore()),
                stickers = FakeStickers(all),
                savedState = SavedStateHandle(),
                homeCountry = "US",
            )
        draw(name, posture, width, height, isDark, fontScale, direction, act, {
            model.prepare()
            // The pretend printer takes a moment to answer.
            waitUntil(timeoutMillis = 5_000) { model.state.value.work == null }
        }) { Sheet(model) }
        // Otherwise it goes on watching its orders during the tests after this one.
        model.viewModelScope.cancel()
    }

    @Composable
    private fun Sheet(model: StickerSheetViewModel) {
        val state by model.state.collectAsState()
        val table by model.table.collectAsState()
        StickerSheetContent(
            state = state,
            table = table,
            cuts = rememberCutStickers(state.draft),
            actions = model.flowActions(onClose = {}, onContacts = {}, onPay = {}, onSaveFile = {}),
            sheetActions = model.sheetActions {},
        )
    }

    private class FakeStickers(
        private val all: List<Sticker>,
    ) : StickerRepository {
        override fun observeStickers(): Flow<List<Sticker>> = flowOf(all)

        override suspend fun createSticker(sticker: NewSticker): Sticker = error("Not used")

        override suspend fun discardUnsavedFiles(uris: Collection<String>) = error("Not used")

        override suspend fun replaceSourceMedia(
            id: Uuid,
            mediaRef: String,
        ): Sticker? = error("Not used")
    }

    private companion object {
        val pdf = "%PDF-1.4".encodeToByteArray()
        val ana = MailingAddress("Ana Ruiz", "18 Alder Street", "", "Portland", "OR", "97205", "US")

        val stickers: List<Sticker> =
            (
                System.getenv("LOGDATE_SCENE_STICKERS")?.let { File(it).listFiles().orEmpty().sorted() }
                    ?: listOf(File("../../../app/android-main/src/debug/assets/sample_note_photo.jpg").canonicalFile)
            ).map { file ->
                val picture = ImageIO.read(file)
                Sticker(
                    id = Uuid.random(),
                    kind = StickerKind.CUTOUT,
                    artwork = StickerArtwork(file.toURI().toString(), "", picture.width, picture.height),
                    maskUri = null,
                    source = StickerSource.Cutout(mediaRef = "", engine = "manual"),
                    sourceCapturedAt = null,
                    sourcePlace = null,
                    favorite = false,
                    style = StickerStyle.Default,
                    label = file.nameWithoutExtension.removePrefix("st-"),
                    description = null,
                    createdAt = Clock.System.now(),
                    updatedAt = Clock.System.now(),
                    syncVersion = 0,
                )
            }
    }
}
