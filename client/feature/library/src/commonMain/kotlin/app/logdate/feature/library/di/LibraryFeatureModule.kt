package app.logdate.feature.library.di

import app.logdate.feature.library.ui.LibraryViewModel
import app.logdate.feature.library.ui.add.LibraryAddViewModel
import app.logdate.feature.library.ui.detail.MediaDetailViewModel
import app.logdate.feature.library.ui.pick.LibraryPickViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import kotlin.uuid.Uuid

/**
 * Koin module for Library feature dependencies.
 */
val libraryFeatureModule: Module =
    module {
        viewModel {
            LibraryViewModel(
                notesRepository = get(),
                indexedMediaRepository = get(),
                preferences = get(),
                sizeReader = get(),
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
        viewModel { LibraryAddViewModel(addMedia = get()) }
        viewModel { (mediaId: Uuid) ->
            MediaDetailViewModel(
                mediaId = mediaId,
                notesRepository = get(),
                journalContentRepository = get(),
                indexedMediaRepository = get(),
                resolveLocationToPlaceUseCase = get(),
                remoteDisplayManager = get(),
                transcriptionRepository = get(),
                sharingLauncher = get(),
            )
        }
    }
