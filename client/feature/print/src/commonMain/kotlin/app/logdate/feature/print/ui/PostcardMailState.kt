package app.logdate.feature.print.ui

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrinterInfo
import app.logdate.feature.print.order.Quote
import app.logdate.feature.print.photos.CardPhoto
import kotlinx.serialization.Serializable

/** The steps of mailing a card, in order. */
@Serializable
enum class PostcardStep {
    Front,
    Back,
    Address,
    Review,
    Placed,
    ;

    companion object {
        /** The steps someone works through. [Placed] is what they arrive at. */
        val working = entries - Placed
    }
}

/** Something the person has to know about, shown where they can act on it. */
sealed interface PostcardNotice {
    /** The printer can't find this address. It is back in the form, ready to correct. */
    data class UnknownAddress(
        val name: String,
    ) : PostcardNotice

    /** There are several homes at [address]. The card waits for which one. */
    data class NeedsUnit(
        val address: MailingAddress,
    ) : PostcardNotice

    /** The payment was refused. [method] is what was tried. */
    data class Declined(
        val method: PaymentMethod,
    ) : PostcardNotice

    data object NotSent : PostcardNotice

    data object TooLateToCancel : PostcardNotice

    data object Saved : PostcardNotice

    data object NotSaved : PostcardNotice

    /** A contact was picked, but its address couldn't be read. */
    data object NoContact : PostcardNotice
}

/** What the screen is busy with, if anything. */
enum class PostcardWork { Paying, Saving }

/**
 * Everything the postcard screens show.
 *
 * @property photos The pictures that can go on the front, the chosen one among them.
 * @property people Everyone who can be picked: the people this card goes to, and those earlier cards went to.
 * @property form The address being typed, or null when nobody is being added.
 * @property showsFormProblems Whether to point out what is wrong with [form]. Off until someone
 *   tries to go on, so a form isn't covered in errors before they have typed anything.
 * @property isChoosingPayment Whether every payment method is shown instead of the chosen one.
 * @property orders What was ordered, one for each person. Empty until the card is placed.
 */
data class PostcardMailState(
    val step: PostcardStep,
    val draft: PostcardDraft,
    val photos: List<CardPhoto>,
    val people: List<MailingAddress>,
    val form: MailingAddress?,
    val printer: PrinterInfo,
    val quote: Quote,
    val paymentMethods: List<PaymentMethod>,
    val payment: PaymentMethod,
    val showsFormProblems: Boolean = false,
    val isChoosingPayment: Boolean = false,
    val work: PostcardWork? = null,
    val notice: PostcardNotice? = null,
    val orders: List<PrintOrder> = emptyList(),
) {
    /** Whether Next would do something. */
    val canGoOn: Boolean get() = step != PostcardStep.Address || draft.recipients.isNotEmpty() || form?.isBlank == false

    /** Whether Pay would do something. A question about the address or the payment comes first. */
    val canPay: Boolean get() = work == null && notice !is PostcardNotice.NeedsUnit && notice !is PostcardNotice.Declined
}
