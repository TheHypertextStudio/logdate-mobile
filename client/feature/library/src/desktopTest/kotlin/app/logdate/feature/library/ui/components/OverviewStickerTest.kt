package app.logdate.feature.library.ui.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.feature.library.fakes.fakeSticker
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.feature.library.ui.LibraryMediaItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class OverviewStickerTest {
    @Test
    fun `a sticker stays inside its tile while the Library is zoomed out`() {
        val made = Instant.parse("2026-12-20T12:00:00Z")
        val sticker = fakeSticker(made)
        val tile =
            OverviewTile(
                item = LibraryMediaItem(sticker.id, "", isVideo = false, made, sticker = sticker),
                group = LibraryGroupTitle.Place(null),
                start = 0,
                top = 0,
                width = 40,
                height = 40,
            )
        val look = OverviewLook(waiting = Color.Gray, outline = Color.Black, ink = Color.Black, recording = ColorPainter(Color.Black))
        val screen = ImageBitmap(100, 100)

        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(screen), Size(100f, 100f)) {
            drawTile(tile, picture = ColorPainter(Color.Red), look = look)
        }

        val pixels = screen.toPixelMap()
        assertEquals(Color.Red, pixels[20, 20])
        assertEquals(Color.Gray.value, pixels[1, 1].value, "Its tile shows around it")
        assertEquals(0f, pixels[60, 20].alpha, "The tile beside it is untouched")
        assertEquals(0f, pixels[20, 60].alpha, "The tile below it is untouched")
    }
}
