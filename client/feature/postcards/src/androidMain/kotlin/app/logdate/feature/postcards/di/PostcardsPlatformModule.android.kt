package app.logdate.feature.postcards.di

import android.content.Context
import app.logdate.feature.postcards.AndroidCanvasImageFiles
import app.logdate.feature.postcards.memories.PictureShapes
import app.logdate.feature.postcards.ui.CanvasImageFiles
import app.logdate.feature.postcards.ui.pictureAspectRatio
import org.koin.core.module.Module
import org.koin.dsl.module

actual val postcardsPlatformModule: Module =
    module {
        single<CanvasImageFiles> { AndroidCanvasImageFiles(get()) }
        single<PictureShapes> {
            val context = get<Context>()
            PictureShapes { uri -> pictureAspectRatio(context, uri) }
        }
    }
