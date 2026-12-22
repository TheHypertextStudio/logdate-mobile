package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

class StickerColorsTest {
    @Test
    fun `six digits are an opaque color`() {
        assertEquals(Color.White, parseStickerColor("#FFFFFF", Color.Black))
        assertEquals(Color(0xFFFF0000), parseStickerColor("#ff0000", Color.Black))
        assertEquals(Color(0xFF00FF00), parseStickerColor("00FF00", Color.Black))
    }

    @Test
    fun `eight digits carry alpha first`() {
        assertEquals(0.5f, parseStickerColor("#80FF0000", Color.Black).alpha, 0.01f)
    }

    @Test
    fun `anything else falls back`() {
        for (input in listOf(null, "", "#", "#FFF", "#GGGGGG", "#-FFFFF", "#FFFFFFFFFF")) {
            assertEquals(Color.Magenta, parseStickerColor(input, Color.Magenta), "input $input")
        }
    }
}
