package app.logdate.feature.rewind.ui.detail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

class ReadableInkTest {
    @Test
    fun `text on any solid panel color reaches the contrast that small text needs`() {
        for (red in 0..255 step 15) {
            for (green in 0..255 step 15) {
                for (blue in 0..255 step 15) {
                    val background = Color(red, green, blue)
                    assertTrue(contrast(readableInkOn(background), background) >= 4.5f, "Too faint on $red, $green, $blue")
                }
            }
        }
    }

    private fun contrast(
        a: Color,
        b: Color,
    ): Float = (max(a.luminance(), b.luminance()) + 0.05f) / (min(a.luminance(), b.luminance()) + 0.05f)
}
