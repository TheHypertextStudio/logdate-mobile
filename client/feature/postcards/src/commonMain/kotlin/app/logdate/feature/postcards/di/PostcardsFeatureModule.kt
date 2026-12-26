package app.logdate.feature.postcards.di

import app.logdate.client.media.MediaSizeReader
import app.logdate.feature.postcards.memories.CanvasCovers
import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.FinishedCanvases
import app.logdate.feature.postcards.memories.PictureShapes
import app.logdate.feature.postcards.memories.RepositoryCanvasMemories
import app.logdate.feature.postcards.ui.CanvasEditorViewModel
import app.logdate.feature.postcards.ui.CanvasExporter
import app.logdate.feature.postcards.ui.CanvasGuideSettings
import app.logdate.feature.postcards.ui.CanvasShareViewModel
import app.logdate.feature.postcards.ui.DayCanvasesViewModel
import app.logdate.feature.postcards.ui.PostcardEditorTarget
import app.logdate.feature.postcards.ui.PostcardViewerViewModel
import app.logdate.feature.postcards.ui.StoredCanvasGuideSettings
import app.logdate.feature.postcards.ui.YearCarouselViewModel
import kotlinx.datetime.LocalDate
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
                memories = get(),
                guideSettings = get(),
            )
        }
        viewModel { (day: LocalDate) -> DayCanvasesViewModel(day = day, finished = get(), stickers = get()) }
        viewModel { (year: Int) -> YearCarouselViewModel(year = year, finished = get(), stickers = get(), memories = get()) }
        viewModelOf(::CanvasShareViewModel)
        factory<CanvasGuideSettings> { StoredCanvasGuideSettings(get()) }
        factory { CanvasExporter(get()) }
        factory { FinishedCanvases(get()) }
        factory { CanvasCovers(finished = get(), stickers = get(), flags = get()) }
        // Reads only the start of each file, not the picture, so a day full of photos opens at once.
        factory<PictureShapes> {
            val sizes = get<MediaSizeReader>()
            PictureShapes { uri -> sizes.readSize(uri, isVideo = false)?.let { it.widthPx.toFloat() / it.heightPx } }
        }
        factory<CanvasMemories> { RepositoryCanvasMemories(notes = get(), transcriptions = get(), media = get(), shapes = get()) }
    }
