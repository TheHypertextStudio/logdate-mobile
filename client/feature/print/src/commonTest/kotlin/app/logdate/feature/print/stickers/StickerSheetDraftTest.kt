package app.logdate.feature.print.stickers

import app.logdate.feature.print.product.PrintProducts
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class StickerSheetDraftTest {
    private val wide = sticker(1000, 500)
    private val tall = sticker(300, 900)
    private val safe = PrintProducts.stickerSheets(1).safe

    @Test
    fun stickersKeepTheirShapeAndStayApartInsideTheSheet() {
        val draft =
            StickerSheetDraft()
                .add(wide, StickerSize.Large)
                .add(tall, StickerSize.Medium)
                .filled(emptyList())

        val sheet = draft.sheets.single()
        assertEquals(StickerSize.Large.inches, sheet.first().area.width, 0.001f)
        assertEquals(wide.aspectRatio, sheet.first().area.let { it.width / it.height }, 0.001f)
        sheet.forEach { placed ->
            val area = placed.area
            assertTrue(area.left >= safe.left - 0.01f && area.right <= safe.right + 0.01f, "$area sticks out")
            assertTrue(area.top >= safe.top - 0.01f && area.bottom <= safe.bottom + 0.01f, "$area sticks out")
            sheet.filter { it != placed }.forEach { other ->
                val apart =
                    maxOf(
                        other.area.left - area.right,
                        area.left - other.area.right,
                        other.area.top - area.bottom,
                        area.top - other.area.bottom,
                    )
                assertTrue(apart >= 0.249f, "$area and ${other.area} are too close to cut")
            }
        }
    }

    @Test
    fun moreThanFitsGoesOnAnotherSheet() {
        var draft = StickerSheetDraft()
        repeat(9) { draft = draft.add(sticker(500, 500), StickerSize.Large) }

        assertEquals(listOf(4, 4, 1), draft.sheets.map { it.size })
    }

    @Test
    fun addingAStickerLeavesTheOthersWhereTheyAre() {
        val before = StickerSheetDraft().add(wide).add(tall).add(wide)
        val after = before.add(tall, StickerSize.Small)

        fun StickerSheetDraft.distances() =
            sheets.single().take(3).map {
                it.area.left -
                    sheets
                        .single()
                        .first()
                        .area.left
            }
        assertEquals(before.distances(), after.distances())
    }

    @Test
    fun fillingRepeatsWhatIsThereWithoutAnotherSheet() {
        val draft = StickerSheetDraft().add(wide).add(tall)

        val filled = draft.filled(listOf(sticker(400, 400)))

        assertEquals(1, filled.sheets.size)
        assertEquals(draft.items, filled.items.take(2))
        assertEquals(draft.stickers, filled.stickers)
        assertTrue(filled.items.size > 6)
        assertEquals(filled, filled.filled(emptyList()), "There is no room left")
    }

    @Test
    fun anEmptySheetIsFilledWithWhatThereIs() {
        assertEquals(listOf(wide, tall), StickerSheetDraft().filled(listOf(wide, tall)).stickers)
        assertEquals(StickerSheetDraft(), StickerSheetDraft().filled(emptyList()))
    }

    @Test
    fun anOrderHoldsALimitedNumber() {
        var draft = StickerSheetDraft()
        repeat(StickerSheetDraft.MAX_ITEMS + 5) { draft = draft.add(wide, StickerSize.Small) }

        assertEquals(StickerSheetDraft.MAX_ITEMS, draft.items.size)
        assertTrue(draft.isFull)
        assertEquals(draft, draft.filled(emptyList()))
    }

    @Test
    fun aStickerThatIsTakenAwayIsForgotten() {
        val draft = StickerSheetDraft().add(wide).add(tall).add(wide)

        val left = draft.remove(draft.items[1].id)

        assertEquals(listOf(wide), left.stickers)
        assertEquals(2, left.count(wide.id))
        assertFalse(left.remove(left.items[0].id).sheets.isEmpty())
    }

    @Test
    fun everyPrintedStickerHasABorderToCutThrough() {
        val bare = sticker(600, 400).copy(style = StickerStyle(shape = StickerShape.NONE, outlineWidth = 0f, shadow = true, tilt = 9f))

        val printed = bare.printedStyle

        assertEquals(StickerShape.DIE_CUT, printed.shape)
        assertTrue(printed.outlineWidth > 0f)
        assertEquals(0f, printed.tilt)
        assertFalse(printed.shadow)
        assertEquals(1f, bare.copy(style = StickerStyle(shape = StickerShape.CIRCLE)).aspectRatio)
    }

    @Test
    fun aSheetIsTheSameAfterItIsKept() {
        val draft = StickerSheetDraft().add(wide).add(tall, StickerSize.Small)

        val kept = Json.decodeFromString<StickerSheetDraft>(Json.encodeToString(draft))

        assertEquals(draft, kept)
        assertEquals(draft.sheets, kept.sheets)
    }

    private fun sticker(
        width: Int,
        height: Int,
    ) = SheetSticker(Uuid.random(), StickerArtwork("logdate-media://stickers/a.webp", "", width, height), StickerStyle.Default)
}
