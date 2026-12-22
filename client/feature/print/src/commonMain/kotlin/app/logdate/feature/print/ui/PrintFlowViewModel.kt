package app.logdate.feature.print.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.address.deviceCountryCode
import app.logdate.feature.print.address.problems
import app.logdate.feature.print.address.tidied
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintRequest
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.order.SubmitResult
import app.logdate.feature.print.order.quote
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/**
 * What sets one printed thing apart from another on its way to an order.
 *
 * @property savedAs Where the unfinished draft is kept while the system has closed the app.
 * @property making The steps where the thing itself is made. The address and the review follow.
 * @property item What a draft would be ordered as.
 * @property isReady Whether a draft has anything to print yet.
 */
class PrintFlowKind<D>(
    val savedAs: String,
    val serializer: KSerializer<D>,
    val making: List<PrintStep>,
    val item: (D) -> PrintedItem,
    val isReady: (D) -> Boolean = { true },
)

/**
 * Takes a draft through being made, an address and a review to an order.
 *
 * The draft survives the system closing the app in the background, through [savedState], and is
 * dropped as soon as the order is placed.
 *
 * @param D what the person decides about the thing itself
 * @param first the draft to start with, unless an unfinished one was kept
 * @param firstRecipients who it goes to at first, such as when it is ordered again
 */
abstract class PrintFlowViewModel<D : Any>(
    private val kind: PrintFlowKind<D>,
    first: D,
    firstRecipients: List<MailingAddress>,
    private val printer: PrintProvider,
    private val savedState: SavedStateHandle,
    homeCountry: String?,
) : ViewModel() {
    private val homeCountry = homeCountry ?: deviceCountryCode() ?: MailingAddress.UNITED_STATES
    private val steps = kind.making + PrintStep.Address + PrintStep.Review

    private val _state = MutableStateFlow(initialState(first, firstRecipients))
    val state: StateFlow<PrintFlowState<D>> = _state.asStateFlow()

    /** Stays the same when a failed order is tried again, so nothing can be printed twice. */
    private var requestId = Uuid.random()

    init {
        viewModelScope.launch {
            printer.observeOrders().collect { orders -> showOrders(orders) }
        }
    }

    private fun showOrders(all: List<PrintOrder>) =
        _state.update { current ->
            val people = (current.recipients + current.people + all.map { it.recipient }).distinct()
            val placed = current.orders.map { it.id }.toSet()
            current.copy(people = people.take(PEOPLE_SHOWN), orders = all.filter { it.id in placed }.asReversed())
        }

    protected fun editDraft(change: (D) -> D) = update { it.copy(draft = change(it.draft)) }

    /** Adds [person] to this order, or takes them off it. */
    fun togglePerson(person: MailingAddress) =
        update { current ->
            val chosen = current.recipients
            val changed = if (person in chosen) chosen - person else (chosen + person).take(RECIPIENTS_MAX)
            current.copy(recipients = changed, notice = null)
        }

    fun editForm(address: MailingAddress) = update { it.copy(form = address) }

    /** Opens an empty form for one more person. */
    fun addPerson() = update { it.copy(form = it.form ?: emptyForm(), showsFormProblems = false, notice = null) }

    /** Puts the address someone picked from their contacts into the form, for them to check. Null when it couldn't be read. */
    fun useContact(address: MailingAddress?) =
        update {
            if (address == null) {
                it.copy(notice = PrintNotice.NoContact)
            } else {
                val form = address.copy(countryCode = address.countryCode.ifBlank { homeCountry }).tidied()
                it.copy(form = form, showsFormProblems = true, notice = null)
            }
        }

    /** Closes the form without adding anyone. */
    fun closeForm() = update { it.copy(form = null, showsFormProblems = false, notice = null) }

    /** Adds the person in the form to the order. Returns false, and shows why, when the address isn't complete. */
    fun addFromForm(): Boolean {
        val address = _state.value.form?.completed()
        update { current ->
            if (address == null) {
                current.copy(showsFormProblems = true)
            } else {
                val chosen = (current.recipients + address).distinct().take(RECIPIENTS_MAX)
                current.copy(
                    recipients = chosen,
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
        val following = steps.getOrNull(steps.indexOf(current.step) + 1) ?: return
        val isDone = if (current.step == PrintStep.Address) addressesAreDone(current) else current.isReady
        if (isDone) goTo(following)
    }

    private fun addressesAreDone(current: PrintFlowState<D>): Boolean =
        if (current.form == null || current.form.isBlank) current.recipients.isNotEmpty() else addFromForm()

    /** Goes back one step. Returns false when there is none, so the screen should close. */
    fun back(): Boolean {
        val current = _state.value
        val previous = steps.getOrNull(steps.indexOf(current.step) - 1)
        when {
            current.work != null -> Unit
            current.isChoosingPayment -> update { it.copy(isChoosingPayment = false) }
            previous == null -> return false
            else -> goTo(previous)
        }
        return true
    }

    private fun goTo(step: PrintStep) =
        update {
            val nobodyToPick = step == PrintStep.Address && it.people.isEmpty()
            it.copy(
                step = step,
                notice = null,
                isChoosingPayment = false,
                form = if (nobodyToPick) it.form ?: emptyForm() else it.form.takeIf { step == PrintStep.Address },
            )
        }

    /** Goes from the review back to who it goes to. Next returns to the review. */
    fun changeAddress() {
        if (_state.value.work == null) goTo(PrintStep.Address)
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
            val asked = (current.notice as? PrintNotice.NeedsUnit)?.address ?: return@update current
            val answered = if (unit.isNullOrBlank()) asked.copy(hasNoUnit = true) else asked.copy(line2 = unit.trim())

            fun List<MailingAddress>.corrected() = map { if (it == asked) answered else it }
            current.copy(
                recipients = current.recipients.corrected(),
                people = current.people.corrected(),
                notice = null,
            )
        }

    /**
     * Places the order. This is the one moment anything leaves the device, so it only ever runs
     * from the Pay button.
     *
     * @param makeFile draws the print file, or returns null when a picture can't be read
     */
    fun pay(makeFile: suspend (D) -> ByteArray?) {
        val current = _state.value
        if (!current.canPay || current.step != PrintStep.Review || current.recipients.isEmpty()) return
        update { it.copy(work = PrintWork.Paying, notice = null) }
        viewModelScope.launch {
            val result =
                attempt("Could not send the order") {
                    makeFile(current.draft)?.let { file ->
                        printer.submit(PrintRequest(requestId, current.item, file, current.recipients, current.payment))
                    }
                } ?: SubmitResult.Failed
            // A refused order was never placed. One that failed on the way might have been, so it keeps its id.
            if (result != SubmitResult.Failed) requestId = Uuid.random()
            update { it.copy(work = null).after(result) }
            if (result is SubmitResult.Accepted) savedState.remove<String>(kind.savedAs)
        }
    }

    private fun PrintFlowState<D>.after(result: SubmitResult): PrintFlowState<D> =
        when (result) {
            is SubmitResult.Accepted -> {
                copy(step = PrintStep.Placed, orders = result.orders)
            }

            is SubmitResult.UnknownAddress -> {
                copy(
                    step = PrintStep.Address,
                    recipients = recipients - result.address,
                    people = people - result.address,
                    form = result.address,
                    notice = PrintNotice.UnknownAddress(result.address.shortName),
                )
            }

            is SubmitResult.NeedsUnit -> {
                copy(notice = PrintNotice.NeedsUnit(result.address))
            }

            SubmitResult.Declined -> {
                copy(notice = PrintNotice.Declined(payment), isChoosingPayment = true)
            }

            SubmitResult.Failed -> {
                copy(notice = PrintNotice.NotSent)
            }
        }

    /** Cancels everything that was just ordered. */
    fun cancelOrder() {
        val orders = _state.value.orders
        viewModelScope.launch {
            val cancelled = orders.map { attempt("Could not cancel the order") { printer.cancel(it.id) } ?: false }
            if (false in cancelled) _state.update { it.copy(notice = PrintNotice.TooLateToCancel) }
        }
    }

    /**
     * Writes the print file where the person chose.
     *
     * @param write puts the file there, and returns whether that worked
     */
    fun save(
        makeFile: suspend (D) -> ByteArray?,
        write: suspend (ByteArray) -> Boolean,
    ) {
        if (_state.value.work != null) return
        val draft = _state.value.draft
        update { it.copy(work = PrintWork.Saving, notice = null) }
        viewModelScope.launch {
            val isSaved = attempt("Could not save the print file") { makeFile(draft)?.let { write(it) } } ?: false
            update { it.copy(work = null, notice = if (isSaved) PrintNotice.Saved else PrintNotice.NotSaved) }
        }
    }

    private fun emptyForm() = MailingAddress(countryCode = homeCountry)

    private fun update(change: (PrintFlowState<D>) -> PrintFlowState<D>) {
        _state.update { current ->
            val changed = change(current)
            val item = kind.item(changed.draft)
            changed.copy(item = item, isReady = kind.isReady(changed.draft), quote = printer.quote(item, changed.recipients))
        }
        val latest = _state.value
        if (latest.step != PrintStep.Placed) {
            val saved = SavedDraft(latest.step, latest.draft, latest.recipients, latest.form)
            savedState[kind.savedAs] = Json.encodeToString(SavedDraft.serializer(kind.serializer), saved)
        }
    }

    private fun initialState(
        first: D,
        firstRecipients: List<MailingAddress>,
    ): PrintFlowState<D> {
        val saved = readSaved()
        val draft = saved?.draft ?: first
        val recipients = saved?.recipients ?: firstRecipients
        val item = kind.item(draft)
        return PrintFlowState(
            step = saved?.step ?: steps.first(),
            steps = steps,
            draft = draft,
            item = item,
            isReady = kind.isReady(draft),
            recipients = recipients,
            people = recipients,
            form = saved?.form,
            printer = printer.info,
            quote = printer.quote(item, recipients),
            paymentMethods = printer.paymentMethods,
            payment = printer.paymentMethods.first(),
        )
    }

    private fun readSaved(): SavedDraft<D>? =
        try {
            savedState.get<String>(kind.savedAs)?.let { Json.decodeFromString(SavedDraft.serializer(kind.serializer), it) }
        } catch (e: SerializationException) {
            Napier.e("Could not restore an unfinished order", e)
            null
        }

    @Serializable
    private data class SavedDraft<D>(
        val step: PrintStep,
        val draft: D,
        val recipients: List<MailingAddress>,
        val form: MailingAddress?,
    )

    private companion object {
        const val PEOPLE_SHOWN = 12
        const val RECIPIENTS_MAX = 10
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
