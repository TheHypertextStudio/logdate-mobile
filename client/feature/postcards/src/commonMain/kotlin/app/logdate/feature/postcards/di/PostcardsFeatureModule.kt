package app.logdate.feature.postcards.di

import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.ExportViewModel
import app.logdate.feature.postcards.ui.PostcardViewerViewModel
import app.logdate.feature.postcards.ui.PostcardsCollectionViewModel
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import kotlin.uuid.Uuid

val postcardsFeatureModule =
    module {
        includes(postcardsPlatformModule)
        viewModel { (postcardId: Uuid) ->
            PostcardViewerViewModel(
                postcardId = postcardId,
                postcardRepository = get(),
                stickerRepository = get(),
            )
        }
        viewModel { (target: PostcardEditorTarget) ->
            CanvasEditorViewModel(
                target = target,
                postcardRepository = get(),
                stickerRepository = get(),
                indexedMediaRepository = get(),
            )
        }
        viewModelOf(::PostcardsCollectionViewModel)
        viewModelOf(::ExportViewModel)
    }
