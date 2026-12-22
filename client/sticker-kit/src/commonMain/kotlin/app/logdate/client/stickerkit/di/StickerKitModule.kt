package app.logdate.client.stickerkit.di

import app.logdate.client.stickerkit.StickerBaker
import app.logdate.client.stickerkit.bake.BakedStickerCache
import app.logdate.client.stickerkit.bake.DefaultStickerBaker
import app.logdate.client.stickerkit.bake.platformStickerImageEncoder
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.client.stickerkit.render.ArtworkLoader
import app.logdate.client.stickerkit.render.CoilArtworkLoader
import coil3.PlatformContext
import kotlinx.coroutines.CoroutineDispatcher
import okio.FileSystem
import okio.Path
import org.koin.core.module.Module
import org.koin.core.scope.Scope

/**
 * Binds [StickerBaker] and what it needs: artwork decoding through Coil, the outline cache
 * shared with `StickerImage`, and baked images under the platform cache directory
 * (`stickers/baked`), read and written on the platform's IO dispatcher. Feature modules that
 * bake stickers include this module.
 */
expect val stickerKitModule: Module

internal fun Module.stickerKitBindings(
    fileSystem: FileSystem,
    platformContext: Scope.() -> PlatformContext,
    bakedDirectory: Scope.() -> Path,
    ioDispatcher: CoroutineDispatcher,
) {
    single<ArtworkLoader> { CoilArtworkLoader(platformContext()) }
    single { OutlineCache.Shared }
    single { BakedStickerCache(fileSystem, bakedDirectory()) }
    single { platformStickerImageEncoder() }
    single<StickerBaker> { DefaultStickerBaker(get(), get(), get(), get(), ioDispatcher = ioDispatcher) }
}

internal fun Path.bakedStickers(): Path = this / "stickers" / "baked"
