package app.logdate.feature.stickers.di

import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.UnsupportedSegmentationEngine
import org.koin.core.module.Module
import org.koin.dsl.module

/** Desktop shows stickers but never makes them. */
actual val stickerSegmentationModule: Module =
    module {
        single<StickerSegmentationEngine> { UnsupportedSegmentationEngine() }
    }
