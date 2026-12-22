package app.logdate.feature.print.order

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.product.PrintProduct
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** An amount of money in the smallest unit of United States dollars. */
@Serializable
data class Price(
    val cents: Int,
) {
    operator fun plus(other: Price): Price = Price(cents + other.cents)

    /** "2.00", for a string that supplies the currency sign. */
    val amount: String get() = "${cents / CENTS_PER_DOLLAR}.${(cents % CENTS_PER_DOLLAR).toString().padStart(2, '0')}"

    private companion object {
        const val CENTS_PER_DOLLAR = 100
    }
}

/** What an order costs. Postage is part of [items]. */
@Serializable
data class Quote(
    val items: Price,
    val tax: Price,
) {
    val total: Price get() = items + tax

    operator fun plus(other: Quote): Quote = Quote(items + other.items, tax + other.tax)

    companion object {
        val Nothing = Quote(Price(0), Price(0))
    }
}

/**
 * Something to pay with, as the company that takes the payment names it, such as "Visa ending 4242".
 *
 * LogDate never sees a card number.
 */
@Serializable
data class PaymentMethod(
    val id: String,
    val name: String,
    val detail: String,
)

/**
 * Who prints an order, in the terms a person agrees to before anything leaves the device.
 *
 * @property keepsFilesForDays How long the printer holds on to the pictures, words and addresses.
 * @property isPretend Whether orders go nowhere. The review and the receipt say so.
 */
data class PrinterInfo(
    val name: String,
    val keepsFilesForDays: Int,
    val isPretend: Boolean,
)

/**
 * One finished print file, and the card it was made from.
 *
 * @property id Stays the same when a failed order is tried again.
 * @property card Holds the people it goes to.
 */
class PrintRequest(
    val id: Uuid,
    val product: PrintProduct,
    val file: ByteArray,
    val card: PostcardDraft,
    val payment: PaymentMethod,
)

/** Where an order has got to, as far as the printer reports it. */
enum class PrintStatus {
    /** Paid, and not printed yet, so it can still be changed or cancelled. */
    Open,
    Printing,
    Mailed,
    Arrived,

    /** The post office brought it back. It doesn't say why. */
    Returned,
    Cancelled,
    Refunded,
}

/**
 * When one print of an order happens.
 *
 * @property isAgain Whether this replaces a card that was returned or that came out wrong.
 */
data class PrintRun(
    val startedAt: Instant,
    val printsAt: Instant,
    val mailsOn: LocalDate,
    val arrivesFrom: LocalDate,
    val arrivesTo: LocalDate,
    val isAgain: Boolean,
)

/**
 * One card to one person. A card sent to three people is three orders, because each is printed,
 * mailed and maybe returned on its own.
 *
 * @property card The card as it was sent, so it can be shown and sent again.
 * @property returnedAt When it came back, or null when it hasn't.
 */
data class PrintOrder(
    val id: Uuid,
    val number: String,
    val recipient: MailingAddress,
    val card: PostcardDraft,
    val quote: Quote,
    val payment: PaymentMethod,
    val status: PrintStatus,
    val run: PrintRun,
    val returnedAt: Instant? = null,
)

sealed interface SubmitResult {
    /** One order for each person the card goes to, in the same order. */
    data class Accepted(
        val orders: List<PrintOrder>,
    ) : SubmitResult

    /** The printer can't find [address]. Nothing was charged. */
    data class UnknownAddress(
        val address: MailingAddress,
    ) : SubmitResult

    /** There are several homes at [address], and it doesn't say which. Nothing was charged. */
    data class NeedsUnit(
        val address: MailingAddress,
    ) : SubmitResult

    /** The payment was refused. Nothing was charged. */
    data object Declined : SubmitResult

    /** The printer couldn't be reached or refused the file. Nothing was charged. */
    data object Failed : SubmitResult
}

/**
 * A company that prints and mails, behind one interface so it can be swapped.
 *
 * Nothing outside an implementation knows which company it is. Everything a screen says about the
 * printer comes from [info].
 */
interface PrintProvider {
    val info: PrinterInfo

    /** What someone can pay with. The first is chosen until they pick another. */
    val paymentMethods: List<PaymentMethod>

    /** What one [product] costs, mailed to [address]. */
    fun quote(
        product: PrintProduct,
        address: MailingAddress,
    ): Quote

    /** Every order still remembered, newest first. */
    fun observeOrders(): Flow<List<PrintOrder>>

    /**
     * Places one order for each person on the card, or none. Sending the same [PrintRequest.id] again
     * returns the first orders instead of printing twice.
     */
    suspend fun submit(request: PrintRequest): SubmitResult

    /** Cancels an order that isn't being printed yet. Returns false when it is too late. */
    suspend fun cancel(orderId: Uuid): Boolean

    /** Sends an order that isn't being printed yet, or that was returned, to [address]. Returns false when it is too late. */
    suspend fun changeAddress(
        orderId: Uuid,
        address: MailingAddress,
    ): Boolean

    /** Prints and mails an order once more for free, after it was returned or came out wrong. */
    suspend fun printAgain(orderId: Uuid): Boolean

    /** Pays an order back, after it came out wrong. */
    suspend fun refund(orderId: Uuid): Boolean
}

fun PrintProvider.quote(
    product: PrintProduct,
    recipients: List<MailingAddress>,
): Quote = recipients.fold(Quote.Nothing) { sum, address -> sum + quote(product, address) }
