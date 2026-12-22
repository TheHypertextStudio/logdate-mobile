package app.logdate.feature.stickers.di

import app.logdate.client.media.MediaManager
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.stickers.segmentation.StickerSegmentationEngine
import app.logdate.feature.stickers.segmentation.VisionSegmentationEngine
import org.koin.core.module.Module
import org.koin.dsl.module

actual val stickerSegmentationModule: Module =
    module {
        single<StickerSegmentationEngine> {
            val mediaManager = get<MediaManager>()
            VisionSegmentationEngine(
                mediaFilePath = get<MediaFileResolver>()::filePath,
                readMedia = { uri -> mediaManager.readMedia(uri).data },
            )
        }
    }
