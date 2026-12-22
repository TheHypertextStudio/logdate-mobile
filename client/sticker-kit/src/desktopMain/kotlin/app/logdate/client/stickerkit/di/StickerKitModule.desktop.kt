package app.logdate.client.stickerkit.di

import coil3.PlatformContext
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.File

actual val stickerKitModule: Module =
    module {
        stickerKitBindings(
            fileSystem = FileSystem.SYSTEM,
            platformContext = { PlatformContext.INSTANCE },
            bakedDirectory = { desktopCacheDirectory().bakedStickers() },
            ioDispatcher = Dispatchers.IO,
        )
    }

/** `~/.logdate/cache`, the root the desktop waveform cache uses (`AudioUiModule.desktop.kt`). */
private fun desktopCacheDirectory(): Path = File(System.getProperty("user.home"), ".logdate/cache").absolutePath.toPath()
