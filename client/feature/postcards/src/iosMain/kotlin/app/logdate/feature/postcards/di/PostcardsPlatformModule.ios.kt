package app.logdate.feature.postcards.di

import app.logdate.feature.postcards.IosCanvasImageFiles
import app.logdate.feature.postcards.ui.CanvasImageFiles
import org.koin.core.module.Module
import org.koin.dsl.module

actual val postcardsPlatformModule: Module =
    module {
        single<CanvasImageFiles> { IosCanvasImageFiles() }
    }
