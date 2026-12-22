package app.logdate.feature.stickers.di

import app.logdate.client.stickerkit.di.stickerKitModule
import app.logdate.feature.stickers.maker.StickerMakerViewModel
import app.logdate.feature.stickers.maker.StickerModelPrefetcher
import app.logdate.feature.stickers.maker.StickerSaver
import app.logdate.feature.stickers.navigation.StickerMakerRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import kotlin.uuid.Uuid

/**
 * Bindings for the stickers feature. Sticker storage is bound by the data layer; this module binds each
 * platform's segmentation engine, the sticker kit's baking and outline bindings, and the sticker maker.
 */
val stickersFeatureModule =
    module {
        includes(stickerSegmentationModule)
        includes(stickerKitModule)
        single { StickerModelPrefetcher(engine = get(), scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
        factory { StickerSaver(mediaManager = get(), stickerRepository = get(), notesRepository = get()) }
        viewModel { (route: StickerMakerRoute) ->
            StickerMakerViewModel(
                sourceUri = route.sourceUri,
                sourceNoteId = route.sourceNoteId?.let { id -> runCatching { Uuid.parse(id) }.getOrNull() },
                engine = get(),
                saver = get(),
            )
        }
    }
