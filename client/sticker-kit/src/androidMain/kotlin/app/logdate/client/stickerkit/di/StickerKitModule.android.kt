package app.logdate.client.stickerkit.di

import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual val stickerKitModule: Module =
    module {
        stickerKitBindings(
            fileSystem = FileSystem.SYSTEM,
            platformContext = { androidContext() },
            bakedDirectory = {
                androidContext()
                    .cacheDir.absolutePath
                    .toPath()
                    .bakedStickers()
            },
            ioDispatcher = Dispatchers.IO,
        )
    }
