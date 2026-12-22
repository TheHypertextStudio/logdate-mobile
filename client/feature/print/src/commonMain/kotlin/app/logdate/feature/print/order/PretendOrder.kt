package app.logdate.feature.print.order

import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.PostcardDraft
import io.github.aakira.napier.Napier
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** ZIP codes that don't exist, each trying out something that can happen to an order. */
internal object PretendZip {
    /** The printer doesn't know the address. */
    const val UNKNOWN = "00000"

    /** The printer asks for an apartment or unit. */
    const val NEEDS_UNIT = "00001"

    /** It comes back a minute after it is ordered. */
    const val RETURNED = "00002"

    /** It arrives a minute after it is ordered. */
    const val ARRIVES = "00003"
}

/**
 * What [PretendPrinter] remembers about an order. Where it has got to follows from the time.
 *
 * @property card What orders were kept as while postcards were all there was.
 */
@Serializable
internal data class PretendOrder(
    val id: Uuid,
    val requestId: Uuid,
    val recipient: MailingAddress,
    val item: PrintedItem? = null,
    val card: PostcardDraft? = null,
    val quote: Quote,
    val payment: PaymentMethod,
    val startedAt: Instant,
    val isAgain: Boolean = false,
    val isCancelled: Boolean = false,
    val isRefunded: Boolean = false,
) {
    init {
        require(item != null || card != null) { "An order has to say what it is for" }
    }

    /** Printing again starts right away, because there is nothing left to change. */
    private val printsAt: Instant get() = if (isAgain) startedAt else startedAt + CANCEL_WINDOW

    /** Orders sent to a [PretendZip] move after a minute, so nobody waits a week to see what happens. */
    private val movesAt: Instant get() = startedAt + 1.minutes

    fun status(
        now: Instant,
        zone: TimeZone,
    ): PrintStatus =
        when {
            isCancelled -> PrintStatus.Cancelled
            isRefunded -> PrintStatus.Refunded
            goesTo(PretendZip.RETURNED) && !isAgain && now >= movesAt -> PrintStatus.Returned
            goesTo(PretendZip.ARRIVES) && now >= movesAt -> PrintStatus.Arrived
            now < printsAt -> PrintStatus.Open
            now < mailsAt(zone) -> PrintStatus.Printing
            now < arrivedAt(zone) -> PrintStatus.Mailed
            else -> PrintStatus.Arrived
        }

    /** The next moment [status] can be different, or null when it is settled. */
    fun nextChangeAfter(
        now: Instant,
        zone: TimeZone,
    ): Instant? =
        listOf(movesAt, printsAt, mailsAt(zone), arrivedAt(zone))
            .filter { it > now }
            .minOrNull()
            .takeUnless { isCancelled || isRefunded }

    fun at(
        now: Instant,
        zone: TimeZone,
    ): PrintOrder {
        val status = status(now, zone)
        val mailsOn = mailsOn(zone)
        return PrintOrder(
            id = id,
            number = "T-${id.toString().take(NUMBER_LENGTH).uppercase()}",
            recipient = recipient,
            item = item ?: PrintedItem.Postcard(requireNotNull(card)),
            quote = quote,
            payment = payment,
            status = status,
            run =
                PrintRun(
                    startedAt = startedAt,
                    printsAt = printsAt,
                    mailsOn = mailsOn,
                    arrivesFrom = mailsOn.plus(if (recipient.isUnitedStates) 5 else 10, DateTimeUnit.DAY),
                    arrivesTo = arrivesTo(zone),
                    isAgain = isAgain,
                ),
            returnedAt = movesAt.takeIf { status == PrintStatus.Returned },
        )
    }

    /** The first working day after printing starts. */
    private fun mailsOn(zone: TimeZone): LocalDate =
        generateSequence(printsAt.toLocalDateTime(zone).date) { it.plus(1, DateTimeUnit.DAY) }
            .drop(1)
            .first { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }

    private fun arrivesTo(zone: TimeZone): LocalDate = mailsOn(zone).plus(if (recipient.isUnitedStates) 7 else 20, DateTimeUnit.DAY)

    private fun mailsAt(zone: TimeZone): Instant = mailsOn(zone).atStartOfDayIn(zone)

    private fun arrivedAt(zone: TimeZone): Instant = arrivesTo(zone).atStartOfDayIn(zone)

    private fun goesTo(zip: String): Boolean = recipient.isUnitedStates && recipient.postalCode == zip
}

private val CANCEL_WINDOW = 1.hours
private const val NUMBER_LENGTH = 6

/**
 * Turns orders into text and back, one order a line, newest last.
 *
 * Keeps the newest [MAX_ORDERS] that fit in [MAX_BYTES], so the text stays small however long someone
 * tries printing. A long book that doesn't fit by itself is left out, and the orders around it are kept.
 */
internal object PretendOrderCodec {
    const val MAX_ORDERS = 20
    const val MAX_BYTES = 48 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(orders: List<PretendOrder>): String {
        var used = 0
        return orders
            .takeLast(MAX_ORDERS)
            .asReversed()
            .map { json.encodeToString(it) }
            .filter { line ->
                val size = line.encodeToByteArray().size + 1
                (used + size <= MAX_BYTES).also { fits -> if (fits) used += size }
            }.asReversed()
            .joinToString("\n")
    }

    /** Skips an order that can't be read, so one bad line doesn't lose the others. */
    fun decode(text: String): List<PretendOrder> =
        text.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            try {
                json.decodeFromString<PretendOrder>(line)
            } catch (e: SerializationException) {
                Napier.e("Could not read a test order", e)
                null
            } catch (e: IllegalArgumentException) {
                Napier.e("Could not read a test order", e)
                null
            }
        }
}

/** Where [PretendPrinter] keeps its orders between launches, as the text [PretendOrderCodec] makes. */
interface PretendOrderStore {
    suspend fun read(): String?

    suspend fun write(orders: String)
}
