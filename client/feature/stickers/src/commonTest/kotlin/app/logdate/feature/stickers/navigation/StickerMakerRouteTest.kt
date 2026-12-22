package app.logdate.feature.stickers.navigation

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.activityPresentation
import app.logdate.ui.navigation.hasViewModelsPerVisit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StickerMakerRouteTest {
    private val provider = entryProvider<NavKey> { stickerMakerEntry(onClose = {}) }

    @Test
    fun `the maker is a detail with a context of its own`() {
        assertEquals(ActivityPresentation.Detail("sticker-maker"), provider(StickerMakerRoute()).activityPresentation())
    }

    @Test
    fun `each visit to the maker gets its own view models`() {
        assertTrue(provider(StickerMakerRoute(sourceUri = "file:///lake.jpg")).hasViewModelsPerVisit())
    }
}
