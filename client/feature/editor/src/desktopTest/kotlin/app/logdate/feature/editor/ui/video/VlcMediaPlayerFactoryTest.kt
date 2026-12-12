package app.logdate.feature.editor.ui.video

import java.awt.GraphicsEnvironment
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VlcMediaPlayerFactoryTest {
    @Test
    fun headlessHostsNeverUseTheEmbeddedPlayer() {
        assertTrue(GraphicsEnvironment.isHeadless(), "desktopTest runs headless")

        // A native video surface can't be shown without a display. On a host that has libVLC
        // (a CI runner), the embedded player waits forever on the AWT thread instead of failing.
        assertFalse(VlcMediaPlayerFactory.isAvailable())
    }
}
