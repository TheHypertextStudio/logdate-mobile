package app.logdate.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackTimeTest {
    @Test
    fun `every length reads the same way`() {
        assertEquals("0:00", formatPlaybackTime(0))
        assertEquals("0:42", formatPlaybackTime(42_900))
        assertEquals("12:05", formatPlaybackTime(725_000))
        assertEquals("1:02:03", formatPlaybackTime(3_723_000))
    }

    @Test
    fun `an unknown length is zero`() {
        assertEquals("0:00", formatPlaybackTime(-1))
    }
}
