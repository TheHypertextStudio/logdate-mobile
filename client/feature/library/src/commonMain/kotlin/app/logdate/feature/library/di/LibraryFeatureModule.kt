package app.logdate.feature.library.di

import app.logdate.client.repository.stickers.StickerRepository
import app.logdate.client.stickerkit.di.stickerKitModule
import app.logdate.feature.library.ui.LibraryViewModel
import app.logdate.feature.library.ui.add.LibraryAddViewModel
import app.logdate.feature.library.ui.arrange.HandwrittenPages
import app.logdate.feature.library.ui.arrange.LibraryArrangement
import app.logdate.feature.library.ui.arrange.LibraryContents
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.feature.library.ui.detail.StickerFiles
import app.logdate.feature.library.ui.pick.LibraryPickViewModel
import app.logdate.feature.postcards.memories.CanvasCovers
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import kotlin.uuid.Uuid

/**
 * Koin module for Library feature dependencies.
 */
val libraryFeatureModule: Module =
    module {
        includes(stickerKitModule)
        // The grid and the photo open beside it share one arrangement.
        single { LibraryArrangement(preferences = get()) }
        single { HandwrittenPages(notesRepository = get()) }
        factory { StickerFiles(baker = get(), files = get()) }
        factory {
            LibraryContents(
                notesRepository = get(),
                indexedMediaRepository = get(),
                namePlaces = get(),
                arrangement = get(),
                canvases = get<CanvasCovers>().observeAll(),
                stickers = get<StickerRepository>().observeStickers(),
            )
        }
        viewModel {
            LibraryViewModel(
                contents = get(),
                handwrittenPages = get(),
                indexedMediaRepository = get(),
                preferences = get(),
                mediaSizes = get(),
            )
        }
        viewModel {
            LibraryPickViewModel(
                saveDeviceMedia = get(),
                journalContentRepository = get(),
                journalRepository = get(),
                sharingLauncher = get(),
            )
        }
        viewModel { LibraryAddViewModel(queue = get()) }
        viewModel { (mediaId: Uuid, followsGrid: Boolean) ->
            MediaDetailViewModel(
                mediaId = mediaId,
                notesRepository = get(),
                journalContentRepository = get(),
                indexedMediaRepository = get(),
                resolveLocationToPlaceUseCase = get(),
                remoteDisplayManager = get(),
                transcriptionRepository = get(),
                sharingLauncher = get(),
                handwrittenPages = get(),
                stickerFiles = get(),
                gridContents = if (followsGrid) get() else null,
            )
        }
    }
