package app.logdate.feature.stickers.di

import app.logdate.client.media.MediaManager
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.feature.stickers.maker.FakeNotesRepository
import app.logdate.feature.stickers.maker.FakeStickerRepository
import app.logdate.feature.stickers.maker.RecordingMediaManager
import app.logdate.feature.stickers.maker.StickerMakerState
import app.logdate.feature.stickers.maker.StickerMakerViewModel
import app.logdate.feature.stickers.maker.StickerModelPrefetcher
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import app.logdate.feature.stickers.segmentation.FakeStickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class StickersFeatureModuleTest {
    @Test
    fun `the sticker maker resolves from what the app provides`() {
        val app =
            koinApplication {
                modules(
                    stickersFeatureModule,
                    module {
                        single<StickerSegmentationEngine> { FakeStickerSegmentationEngine() }
                        single<StickerRepository> { FakeStickerRepository() }
                        single<MediaManager> { RecordingMediaManager() }
                        single<JournalNotesRepository> { FakeNotesRepository() }
                    },
                )
            }
        try {
            val viewModel = app.koin.get<StickerMakerViewModel> { parametersOf(StickerMakerRoute()) }

            assertEquals(StickerMakerState.Start, viewModel.state.value)
            assertNotNull(app.koin.getOrNull<StickerModelPrefetcher>())
        } finally {
            app.close()
        }
    }
}
