package app.logdate.feature.stickers.maker.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class StickerAspectRatioTest {
    @Test
    fun `artwork keeps its own proportions`() {
        assertEquals(2f, aspectRatioOf(width = 300, height = 150))
    }

    @Test
    fun `legacy artwork with no size is drawn square`() {
        assertEquals(1f, aspectRatioOf(width = 0, height = 0))
    }

    @Test
    fun `extreme strips are limited`() {
        assertEquals(5f, aspectRatioOf(width = 1000, height = 10))
    }
}
