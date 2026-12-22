package app.logdate.feature.postcards.di

import app.logdate.feature.postcards.IosCanvasImageFiles
import app.logdate.feature.postcards.memories.PictureShapes
import app.logdate.feature.postcards.ui.CanvasImageFiles
import app.logdate.feature.postcards.ui.pictureAspectRatio
import coil3.PlatformContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val postcardsPlatformModule: Module =
    module {
        single<CanvasImageFiles> { IosCanvasImageFiles() }
        single<PictureShapes> { PictureShapes { uri -> pictureAspectRatio(PlatformContext.INSTANCE, uri) } }
    }
