package app.logdate.feature.stickers.di

import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.stickers.segmentation.MlKitSegmentationEngine
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val stickerSegmentationModule: Module =
    module {
        single<StickerSegmentationEngine> {
            MlKitSegmentationEngine(androidContext(), mediaFilePath = get<MediaFileResolver>()::filePath)
        }
    }
