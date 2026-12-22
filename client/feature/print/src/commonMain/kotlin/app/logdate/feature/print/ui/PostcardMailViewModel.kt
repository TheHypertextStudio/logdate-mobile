package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.address.deviceCountryCode
import app.logdate.feature.print.address.problems
import app.logdate.feature.print.address.tidied
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintRequest
import app.logdate.feature.print.order.SubmitResult
import app.logdate.feature.print.order.quote
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.photos.CardPhotos
import app.logdate.feature.print.product.PrintProducts
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/**
 * What a card starts from.
 *
 * @property day The day the picture is from, whose other pictures are offered too.
 * @property isFinished Whether the picture is a whole card front already.
 * @property card A card sent before, to send again as it was.
 */
data class PostcardStart(
    val photoUri: String,
    val day: LocalDate? = null,
    val isFinished: Boolean = false,
    val card: PostcardDraft? = null,
)

/**
 * Takes one picture through front, back, address and review to an order.
 *
 * The draft survives the system closing the app in the background, through [savedState], and is
 * dropped as soon as the card is placed.
 */
class PostcardMailViewModel(
    private val start: PostcardStart,
    private val printer: PrintProvider,
    private val photos: CardPhotos,
    private val savedState: SavedStateHandle,
    private val homeCountry: String = deviceCountryCode() ?: MailingAddress.UNITED_STATES,
) : ViewModel() {
    private val product = PrintProducts.Postcard

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<PostcardMailState> = _state.asStateFlow()

    /** Stays the same when a failed order is tried again, so no card can be printed twice. */
    private var requestId = Uuid.random()

    init {
        viewModelScope.launch {
            val found = attempt("Could not find other pictures for the card") { photos.near(start.photoUri, start.day) }
            if (found != null) _state.update { it.copy(photos = found) }
        }
        viewModelScope.launch {
            printer.observeOrders().collect { orders -> showOrders(orders) }
        }
    }

    private fun showOrders(all: List<PrintOrder>) =
        _state.update { current ->
            val people = (current.draft.recipients + current.people + all.map { it.recipient }).distinct()
            val placed = current.orders.map { it.id }.toSet()
            current.copy(people = people.take(PEOPLE_SHOWN), orders = all.filter { it.id in placed }.asReversed())
        }

    fun edit(change: (PostcardDraft) -> PostcardDraft) =
        update { current ->
            val draft = change(current.draft)
            current.copy(
                draft =
                    draft.copy(
                        caption = draft.caption.take(PostcardDraft.CAPTION_MAX),
                        message = draft.message.take(PostcardDraft.MESSAGE_MAX),
                    ),
            )
        }

    fun choosePhoto(photo: CardPhoto) =
        edit { draft ->
            if (draft.photoUri == photo.uri) {
                draft
            } else {
                draft.copy(photoUri = photo.uri, placement = PhotoPlacement(), isFinished = start.isFinished && photo.uri == start.photoUri)
            }
        }

    /** Adds [person] to this card, or takes them off it. */
    fun togglePerson(person: MailingAddress) =
        update { current ->
            val chosen = current.draft.recipients
            val changed = if (person in chosen) chosen - person else (chosen + person).take(PostcardDraft.RECIPIENTS_MAX)
            current.copy(draft = current.draft.copy(recipients = changed), notice = null)
        }

    fun editForm(address: MailingAddress) = update { it.copy(form = address) }

    /** Opens an empty form for one more person. */
    fun addPerson() = update { it.copy(form = it.form ?: emptyForm(), showsFormProblems = false, notice = null) }

    /** Puts the address someone picked from their contacts into the form, for them to check. Null when it couldn't be read. */
    fun useContact(address: MailingAddress?) =
        update {
            if (address == null) {
                it.copy(notice = PostcardNotice.NoContact)
            } else {
                val form = address.copy(countryCode = address.countryCode.ifBlank { homeCountry }).tidied()
                it.copy(form = form, showsFormProblems = true, notice = null)
            }
        }

    /** Closes the form without adding anyone. */
    fun closeForm() = update { it.copy(form = null, showsFormProblems = false, notice = null) }

    /** Adds the person in the form to the card. Returns false, and shows why, when the address isn't complete. */
    fun addFromForm(): Boolean {
        val address = _state.value.form?.completed()
        update { current ->
            if (address == null) {
                current.copy(showsFormProblems = true)
            } else {
                val chosen = (current.draft.recipients + address).distinct().take(PostcardDraft.RECIPIENTS_MAX)
                current.copy(
                    draft = current.draft.copy(recipients = chosen),
                    people = (listOf(address) + current.people).distinct().take(PEOPLE_SHOWN),
                    form = null,
                    showsFormProblems = false,
                    notice = null,
                )
            }
        }
        return address != null
    }

    fun next() {
        val current = _state.value
        when (current.step) {
            PostcardStep.Front -> goTo(PostcardStep.Back)
            PostcardStep.Back -> goTo(PostcardStep.Address)
            PostcardStep.Address -> if (addressesAreDone(current)) goTo(PostcardStep.Review)
            PostcardStep.Review, PostcardStep.Placed -> Unit
        }
    }

    private fun addressesAreDone(current: PostcardMailState): Boolean =
        if (current.form == null || current.form.isBlank) current.draft.recipients.isNotEmpty() else addFromForm()

    /** Goes back one step. Returns false when there is none, so the screen should close. */
    fun back(): Boolean {
        val current = _state.value
        val previous = PostcardStep.working.getOrNull(PostcardStep.working.indexOf(current.step) - 1)
        when {
            current.work != null -> Unit
            current.isChoosingPayment -> update { it.copy(isChoosingPayment = false) }
            previous == null -> return false
            else -> goTo(previous)
        }
        return true
    }

    private fun goTo(step: PostcardStep) =
        update {
            val nobodyToPick = step == PostcardStep.Address && it.people.isEmpty()
            it.copy(
                step = step,
                notice = null,
                isChoosingPayment = false,
                form = if (nobodyToPick) it.form ?: emptyForm() else it.form.takeIf { step == PostcardStep.Address },
            )
        }

    fun changePayment() = update { it.copy(isChoosingPayment = true) }

    fun choosePayment(method: PaymentMethod) = update { it.copy(payment = method, isChoosingPayment = false, notice = null) }

    /**
     * Answers the printer's question about which home at an address.
     *
     * @param unit null when there is no apartment or unit
     */
    fun answerUnit(unit: String?) =
        update { current ->
            val asked = (current.notice as? PostcardNotice.NeedsUnit)?.address ?: return@update current
            val answered = if (unit.isNullOrBlank()) asked.copy(hasNoUnit = true) else asked.copy(line2 = unit.trim())

            fun List<MailingAddress>.corrected() = map { if (it == asked) answered else it }
            current.copy(
                draft = current.draft.copy(recipients = current.draft.recipients.corrected()),
                people = current.people.corrected(),
                notice = null,
            )
        }

    /**
     * Places the order. This is the one moment the card leaves the device, so it only ever runs
     * from the Pay button.
     *
     * @param makeFile draws the print file, or returns null when the photo can't be read
     */
    fun pay(makeFile: suspend (PostcardDraft) -> ByteArray?) {
        val current = _state.value
        if (!current.canPay || current.step != PostcardStep.Review || current.draft.recipients.isEmpty()) return
        update { it.copy(work = PostcardWork.Paying, notice = null) }
        viewModelScope.launch {
            val result =
                attempt("Could not send the postcard") {
                    makeFile(current.draft)?.let { file ->
                        printer.submit(PrintRequest(requestId, product, file, current.draft, current.payment))
                    }
                } ?: SubmitResult.Failed
            // A refused order was never placed. One that failed on the way might have been, so it keeps its id.
            if (result != SubmitResult.Failed) requestId = Uuid.random()
            update { it.copy(work = null).after(result) }
            if (result is SubmitResult.Accepted) savedState.remove<String>(SAVED_DRAFT)
        }
    }

    private fun PostcardMailState.after(result: SubmitResult): PostcardMailState =
        when (result) {
            is SubmitResult.Accepted -> {
                copy(step = PostcardStep.Placed, orders = result.orders)
            }

            is SubmitResult.UnknownAddress -> {
                copy(
                    step = PostcardStep.Address,
                    draft = draft.copy(recipients = draft.recipients - result.address),
                    people = people - result.address,
                    form = result.address,
                    notice = PostcardNotice.UnknownAddress(result.address.shortName),
                )
            }

            is SubmitResult.NeedsUnit -> {
                copy(notice = PostcardNotice.NeedsUnit(result.address))
            }

            SubmitResult.Declined -> {
                copy(notice = PostcardNotice.Declined(payment), isChoosingPayment = true)
            }

            SubmitResult.Failed -> {
                copy(notice = PostcardNotice.NotSent)
            }
        }

    /** Cancels every card that was just ordered. */
    fun cancelOrder() {
        val orders = _state.value.orders
        viewModelScope.launch {
            val cancelled = orders.map { attempt("Could not cancel the postcard") { printer.cancel(it.id) } ?: false }
            if (false in cancelled) _state.update { it.copy(notice = PostcardNotice.TooLateToCancel) }
        }
    }

    /**
     * Writes the print file where the person chose.
     *
     * @param write puts the file there, and returns whether that worked
     */
    fun save(
        makeFile: suspend (PostcardDraft) -> ByteArray?,
        write: suspend (ByteArray) -> Boolean,
    ) {
        if (_state.value.work != null) return
        val draft = _state.value.draft
        update { it.copy(work = PostcardWork.Saving, notice = null) }
        viewModelScope.launch {
            val isSaved = attempt("Could not save the print file") { makeFile(draft)?.let { write(it) } } ?: false
            update { it.copy(work = null, notice = if (isSaved) PostcardNotice.Saved else PostcardNotice.NotSaved) }
        }
    }

    private fun emptyForm() = MailingAddress(countryCode = homeCountry)

    private fun update(change: (PostcardMailState) -> PostcardMailState) {
        _state.update { current -> change(current).let { it.copy(quote = printer.quote(product, it.draft.recipients)) } }
        val latest = _state.value
        if (latest.step != PostcardStep.Placed) {
            savedState[SAVED_DRAFT] = Json.encodeToString(SavedDraft(latest.step, latest.draft, latest.form))
        }
    }

    private fun initialState(): PostcardMailState {
        val saved = readSavedDraft()
        val draft = saved?.draft ?: start.card ?: PostcardDraft(start.photoUri, isFinished = start.isFinished)
        return PostcardMailState(
            step = saved?.step ?: PostcardStep.Front,
            draft = draft,
            photos = listOf(CardPhoto(start.photoUri)),
            people = draft.recipients,
            form = saved?.form,
            printer = printer.info,
            quote = printer.quote(product, draft.recipients),
            paymentMethods = printer.paymentMethods,
            payment = printer.paymentMethods.first(),
        )
    }

    private fun readSavedDraft(): SavedDraft? =
        try {
            savedState.get<String>(SAVED_DRAFT)?.let { Json.decodeFromString<SavedDraft>(it) }
        } catch (e: SerializationException) {
            Napier.e("Could not restore the postcard draft", e)
            null
        }

    @Serializable
    private data class SavedDraft(
        val step: PostcardStep,
        val draft: PostcardDraft,
        val form: MailingAddress?,
    )

    private companion object {
        const val SAVED_DRAFT = "print.postcardDraft"
        const val PEOPLE_SHOWN = 12
    }
}

/** The address ready for a printer, or null while something is missing. */
internal fun MailingAddress.completed(): MailingAddress? = tidied().takeIf { it.problems().isEmpty() }

/** Runs [action], and returns null after logging [failure] when it throws. */
internal suspend fun <T> attempt(
    failure: String,
    action: suspend () -> T,
): T? =
    try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.e(failure, e)
        null
    }
