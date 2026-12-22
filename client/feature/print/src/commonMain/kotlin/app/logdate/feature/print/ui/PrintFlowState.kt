package app.logdate.feature.print.ui

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.order.PrinterInfo
import app.logdate.feature.print.order.Quote
import kotlinx.serialization.Serializable

/** The steps of ordering something printed. Each thing has its own first ones, and shares the rest. */
@Serializable
enum class PrintStep { Front, Back, Sheet, Book, Pages, Cover, Address, Review, Placed }

/** Something the person has to know about, shown where they can act on it. */
sealed interface PrintNotice {
    /** The printer can't find this address. It is back in the form, ready to correct. */
    data class UnknownAddress(
        val name: String,
    ) : PrintNotice

    /** There are several homes at [address]. The order waits for which one. */
    data class NeedsUnit(
        val address: MailingAddress,
    ) : PrintNotice

    /** The payment was refused. [method] is what was tried. */
    data class Declined(
        val method: PaymentMethod,
    ) : PrintNotice

    data object NotSent : PrintNotice

    data object TooLateToCancel : PrintNotice

    data object Saved : PrintNotice

    data object NotSaved : PrintNotice

    /** A contact was picked, but its address couldn't be read. */
    data object NoContact : PrintNotice
}

/** What the screen is busy with, if anything. */
enum class PrintWork { Paying, Saving }

/**
 * Everything the screens show while something is made, ordered and paid for.
 *
 * @param D what the person decides about the thing itself
 * @property steps The steps someone works through. [PrintStep.Placed] is what they arrive at.
 * @property item What would be ordered now.
 * @property isReady Whether there is something to print yet.
 * @property recipients Who it goes to.
 * @property people Everyone who can be picked: the people this goes to, and those earlier orders went to.
 * @property form The address being typed, or null when nobody is being added.
 * @property showsFormProblems Whether to point out what is wrong with [form]. Off until someone
 *   tries to go on, so a form isn't covered in errors before they have typed anything.
 * @property isChoosingPayment Whether every payment method is shown instead of the chosen one.
 * @property orders What was ordered, one for each person. Empty until the order is placed.
 */
data class PrintFlowState<out D>(
    val step: PrintStep,
    val steps: List<PrintStep>,
    val draft: D,
    val item: PrintedItem,
    val isReady: Boolean,
    val recipients: List<MailingAddress>,
    val people: List<MailingAddress>,
    val form: MailingAddress?,
    val printer: PrinterInfo,
    val quote: Quote,
    val paymentMethods: List<PaymentMethod>,
    val payment: PaymentMethod,
    val showsFormProblems: Boolean = false,
    val isChoosingPayment: Boolean = false,
    val work: PrintWork? = null,
    val notice: PrintNotice? = null,
    val orders: List<PrintOrder> = emptyList(),
) {
    /** Whether Next would do something. */
    val canGoOn: Boolean
        get() = if (step == PrintStep.Address) recipients.isNotEmpty() || form?.isBlank == false else isReady

    /** Whether Pay would do something. A question about the address or the payment comes first. */
    val canPay: Boolean get() = work == null && notice !is PrintNotice.NeedsUnit && notice !is PrintNotice.Declined
}
