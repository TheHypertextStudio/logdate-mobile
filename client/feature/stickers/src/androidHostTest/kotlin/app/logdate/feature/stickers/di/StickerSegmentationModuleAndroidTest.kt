package app.logdate.feature.stickers.di

import android.content.Context
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.stickers.segmentation.MlKitSegmentationEngine
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import io.mockk.mockk
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class StickerSegmentationModuleAndroidTest {
    @Test
    fun `android binds the ML Kit engine without touching Play services`() {
        val strictContext = mockk<Context>()
        val media = module { single { MediaFileResolver(TestDirectories, fileExists = { false }) } }
        val application =
            koinApplication {
                androidContext(strictContext)
                modules(media, stickersFeatureModule)
            }
        try {
            val engine = assertIs<MlKitSegmentationEngine>(application.koin.get<StickerSegmentationEngine>())

            assertEquals("mlkit-subject-segmentation", engine.engineId)
            assertSame(engine, application.koin.get<StickerSegmentationEngine>())
        } finally {
            application.close()
        }
    }
}

/** Stands in for `mediaModule`'s resolver, which needs a real `Context`. */
private object TestDirectories : MediaDirectories {
    override fun directory(collection: MediaCollection): String = "/test/${collection.id}"
}
