package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class UnsupportedSegmentationEngineTest {
    private val engine = UnsupportedSegmentationEngine()

    @Test
    fun `offers no creation`() {
        assertEquals(SegmentationCapabilities.None, engine.capabilities.value)
    }

    @Test
    fun `has no model to prepare`() =
        runTest {
            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), engine.prepare().toList())
        }

    @Test
    fun `open fails as unsupported rather than finding no subject`() =
        runTest {
            assertEquals(
                OpenResult.Failed(SegmentationError.Unexpected("sticker segmentation is not supported on this platform")),
                engine.open("file:///photo.jpg"),
            )
        }
}
