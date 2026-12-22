package app.logdate.feature.stickers.di

import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.MediaManager
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.VisionSegmentationEngine
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class StickerSegmentationModuleIosTest {
    @Test
    fun `iOS binds the Apple Vision engine through the feature module`() {
        val media =
            module {
                single { MediaFileResolver(TestDirectories, fileExists = { false }) }
                single<MediaManager> { InMemoryMediaManager() }
            }
        val application = koinApplication { modules(media, stickersFeatureModule) }
        try {
            val engine = assertIs<VisionSegmentationEngine>(application.koin.get<StickerSegmentationEngine>())

            assertEquals("apple-vision-foreground-instance", engine.engineId)
            assertSame(engine, application.koin.get<StickerSegmentationEngine>())
        } finally {
            application.close()
        }
    }
}

/** Stands in for `mediaModule`'s resolver and media manager. */
private object TestDirectories : MediaDirectories {
    override fun directory(collection: MediaCollection): String = "/test/${collection.id}"
}
