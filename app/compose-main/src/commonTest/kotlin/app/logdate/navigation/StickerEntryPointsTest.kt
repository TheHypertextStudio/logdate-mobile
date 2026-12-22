package app.logdate.navigation

import app.logdate.feature.editor.navigation.EntryEditorRoute
import app.logdate.feature.journals.navigation.JournalsOverviewRoute
import app.logdate.feature.journals.navigation.NoteDetailRoute
import app.logdate.feature.library.navigation.LibraryOverviewRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.SegmentationCapabilities
import app.logdate.feature.stickers.segmentation.UnavailableReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class StickerEntryPointsTest {
    private val automatic =
        SegmentationCapabilities(
            autoSubjects = Capability.Available,
            pickSubject = Capability.Available,
            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
        )
    private val lassoOnly =
        SegmentationCapabilities(
            autoSubjects = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING),
            pickSubject = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING),
            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
        )

    @Test
    fun `creation is offered with the flag on and an engine that finds subjects`() {
        assertTrue(stickerCreationOffered(flagEnabled = true, capabilities = automatic))
    }

    @Test
    fun `creation is hidden while the flag is off`() {
        assertFalse(stickerCreationOffered(flagEnabled = false, capabilities = automatic))
    }

    @Test
    fun `creation is hidden where the engine cannot create`() {
        assertFalse(stickerCreationOffered(flagEnabled = true, capabilities = SegmentationCapabilities.None))
    }

    @Test
    fun `devices without automatic cut-outs still offer creation by drawing`() {
        assertTrue(stickerCreationOffered(flagEnabled = true, capabilities = lassoOnly))
    }

    @Test
    fun `the maker opens on the photo and its note`() {
        val noteId = Uuid.random()

        assertEquals(StickerMakerRoute("file:///lake.jpg", noteId.toString()), stickerMakerRouteFor("file:///lake.jpg", noteId))
        assertEquals(StickerMakerRoute("file:///gallery.jpg", null), stickerMakerRouteFor("file:///gallery.jpg", null))
    }

    @Test
    fun `every screen with Make a sticker prefetches the model`() {
        listOf(MediaDetailRoute::class, LibraryOverviewRoute::class, NoteDetailRoute::class, EntryEditorRoute::class).forEach { route ->
            assertTrue(hostsStickerEntryPoint(route), "$route carries Make a sticker")
        }
        assertFalse(hostsStickerEntryPoint(JournalsOverviewRoute::class))
        assertFalse(hostsStickerEntryPoint(null))
    }
}
