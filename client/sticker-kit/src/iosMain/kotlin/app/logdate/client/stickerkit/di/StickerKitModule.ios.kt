@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.logdate.client.stickerkit.di

import coil3.PlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

actual val stickerKitModule: Module =
    module {
        stickerKitBindings(
            fileSystem = FileSystem.SYSTEM,
            platformContext = { PlatformContext.INSTANCE },
            bakedDirectory = { iosCachesDirectory().bakedStickers() },
            ioDispatcher = Dispatchers.IO,
        )
    }

/** `Library/Caches`, the purgeable directory the iOS image and waveform caches also use. */
private fun iosCachesDirectory(): Path {
    val url =
        NSFileManager.defaultManager.URLForDirectory(
            directory = NSCachesDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
    return requireNotNull(url?.path) { "The iOS caches directory is unavailable" }.toPath()
}
