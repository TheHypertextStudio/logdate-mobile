package app.logdate.feature.stickers.di

import app.logdate.client.stickerkit.StickerBaker
import app.logdate.feature.stickers.maker.StickerModelPrefetcher
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.UnsupportedSegmentationEngine
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertSame

class StickerSegmentationModuleDesktopTest {
    @Test
    fun `desktop binds the unsupported engine through the feature module`() {
        val application = koinApplication { modules(stickersFeatureModule) }
        try {
            assertIs<UnsupportedSegmentationEngine>(application.koin.get<StickerSegmentationEngine>())
        } finally {
            application.close()
        }
    }

    @Test
    fun `the feature module provides the model prefetcher and the sticker baker`() {
        val application = koinApplication { modules(stickersFeatureModule) }
        try {
            val prefetcher = application.koin.get<StickerModelPrefetcher>()

            assertSame(prefetcher, application.koin.get<StickerModelPrefetcher>())
            application.koin.get<StickerBaker>()
        } finally {
            application.close()
        }
    }
}
