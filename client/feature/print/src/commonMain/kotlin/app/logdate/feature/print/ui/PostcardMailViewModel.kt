package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.photos.CardPhotos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * What a card starts from.
 *
 * @property day The day the picture is from, whose other pictures are offered too.
 * @property isFinished Whether the picture is a whole card front already.
 * @property card A card sent before, to send again as it was.
 * @property to Who that card went to.
 */
data class PostcardStart(
    val photoUri: String,
    val day: LocalDate? = null,
    val isFinished: Boolean = false,
    val card: PostcardDraft? = null,
    val to: MailingAddress? = null,
)

/** Takes one picture through front, back, address and review to an order. */
class PostcardMailViewModel(
    private val start: PostcardStart,
    printer: PrintProvider,
    photos: CardPhotos,
    savedState: SavedStateHandle,
    homeCountry: String? = null,
) : PrintFlowViewModel<PostcardDraft>(
        kind = Kind,
        first = start.card ?: PostcardDraft(start.photoUri, isFinished = start.isFinished),
        firstRecipients = listOfNotNull(start.to),
        printer = printer,
        savedState = savedState,
        homeCountry = homeCountry,
    ) {
    private val _photos = MutableStateFlow(listOf(CardPhoto(start.photoUri)))

    /** The pictures that can go on the front, the chosen one among them. */
    val photos: StateFlow<List<CardPhoto>> = _photos.asStateFlow()

    init {
        viewModelScope.launch {
            val found = attempt("Could not find other pictures for the card") { photos.near(start.photoUri, start.day) }
            if (found != null) _photos.value = found
        }
    }

    fun edit(change: (PostcardDraft) -> PostcardDraft) =
        editDraft {
            val draft = change(it)
            draft.copy(caption = draft.caption.take(PostcardDraft.CAPTION_MAX), message = draft.message.take(PostcardDraft.MESSAGE_MAX))
        }

    fun choosePhoto(photo: CardPhoto) =
        edit { draft ->
            if (draft.photoUri == photo.uri) {
                draft
            } else {
                draft.copy(photoUri = photo.uri, placement = PhotoPlacement(), isFinished = start.isFinished && photo.uri == start.photoUri)
            }
        }

    private companion object {
        val Kind =
            PrintFlowKind(
                savedAs = "print.postcardDraft",
                serializer = PostcardDraft.serializer(),
                making = listOf(PrintStep.Front, PrintStep.Back),
                item = PrintedItem::Postcard,
            )
    }
}
