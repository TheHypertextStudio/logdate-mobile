package app.logdate.feature.stickers.maker

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.feature.stickers.segmentation.Capability
import app.logdate.feature.stickers.segmentation.FakeStickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.SegmentationCapabilities
import app.logdate.feature.stickers.segmentation.UnavailableReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class StickerModelPrefetcherTest {
    @Test
    fun `downloads the model once when it still needs downloading`() =
        runTest {
            val engine = FakeStickerSegmentationEngine(initialCapabilities = capabilities(Capability.NeedsDownload(bytes = 4_000_000)))
            val prefetcher = StickerModelPrefetcher(engine, backgroundScope)

            prefetcher.prefetch()
            prefetcher.prefetch()
            runCurrent()

            assertEquals(1, engine.prepareCollections)
        }

    @Test
    fun `checks the model while Android has not looked for it yet`() =
        runTest {
            val engine = FakeStickerSegmentationEngine(initialCapabilities = capabilities(Capability.Preparing(ModelDownloadStatus.Idle)))

            StickerModelPrefetcher(engine, backgroundScope).prefetch()
            runCurrent()

            assertEquals(1, engine.prepareCollections)
        }

    @Test
    fun `checks the model again when an earlier install failed`() =
        runTest {
            val engine =
                FakeStickerSegmentationEngine(
                    initialCapabilities = capabilities(Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)),
                )

            StickerModelPrefetcher(engine, backgroundScope).prefetch()
            runCurrent()

            assertEquals(1, engine.prepareCollections)
        }

    @Test
    fun `does nothing when the model is already available`() =
        runTest {
            val engine = FakeStickerSegmentationEngine(initialCapabilities = capabilities(Capability.Available))

            StickerModelPrefetcher(engine, backgroundScope).prefetch()
            runCurrent()

            assertEquals(0, engine.prepareCollections)
        }

    @Test
    fun `does nothing where automatic cutouts are unavailable`() =
        runTest {
            val engine =
                FakeStickerSegmentationEngine(
                    initialCapabilities = capabilities(Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)),
                )

            StickerModelPrefetcher(engine, backgroundScope).prefetch()
            runCurrent()

            assertEquals(0, engine.prepareCollections)
        }

    private fun capabilities(auto: Capability) =
        SegmentationCapabilities(
            autoSubjects = auto,
            pickSubject = auto,
            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
        )
}
