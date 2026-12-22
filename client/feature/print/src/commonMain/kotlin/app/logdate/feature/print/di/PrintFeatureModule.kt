package app.logdate.feature.print.di

import app.logdate.feature.print.book.BookSources
import app.logdate.feature.print.book.RepositoryBookSources
import app.logdate.feature.print.order.PretendOrderStore
import app.logdate.feature.print.order.PretendPrinter
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.StoredPretendOrders
import app.logdate.feature.print.photos.CardPhotos
import app.logdate.feature.print.photos.RepositoryCardPhotos
import app.logdate.feature.print.ui.BookStart
import app.logdate.feature.print.ui.BookViewModel
import app.logdate.feature.print.ui.OrdersViewModel
import app.logdate.feature.print.ui.PostcardMailViewModel
import app.logdate.feature.print.ui.PostcardStart
import app.logdate.feature.print.ui.StickerSheetStart
import app.logdate.feature.print.ui.StickerSheetViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val printFeatureModule =
    module {
        single<PretendOrderStore> { StoredPretendOrders(get()) }
        single<PrintProvider> { PretendPrinter(store = get()) }
        factory<CardPhotos> { RepositoryCardPhotos(notes = get(), media = get()) }
        viewModel { (start: PostcardStart) ->
            PostcardMailViewModel(start = start, printer = get(), photos = get(), savedState = get())
        }
        viewModel { (start: StickerSheetStart) ->
            StickerSheetViewModel(start = start, printer = get(), stickers = get(), savedState = get())
        }
        factory<BookSources> { RepositoryBookSources(notes = get(), journals = get(), contents = get(), sizes = get()) }
        viewModel { (start: BookStart) ->
            BookViewModel(start = start, printer = get(), library = get(), savedState = get())
        }
        viewModelOf(::OrdersViewModel)
    }
