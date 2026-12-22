package app.logdate.feature.print.order

import app.logdate.feature.print.address.MailingAddress
import io.github.aakira.napier.Napier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * A printer that prints nothing, for trying the whole flow before a real one is chosen.
 *
 * It takes the finished file, checks it the way a real printer would, and drops it. Nothing is
 * uploaded, charged or mailed. The orders themselves stay on the device, in [store].
 *
 * [PretendZip] has addresses that go wrong on purpose, and the second payment method is always declined.
 */
class PretendPrinter(
    private val store: PretendOrderStore,
    private val clock: Clock = Clock.System,
    private val timeZone: () -> TimeZone = TimeZone::currentSystemDefault,
) : PrintProvider {
    override val info = PrinterInfo(name = "Test printer", keepsFilesForDays = 90, isPretend = true)

    override val paymentMethods =
        listOf(
            PaymentMethod(id = "test-accepted", name = "Test card 1", detail = "Always accepted"),
            PaymentMethod(id = DECLINED_METHOD, name = "Test card 2", detail = "Always declined"),
        )

    /** Null until they have been read from [store]. */
    private val orders = MutableStateFlow<List<PretendOrder>?>(null)
    private val changes = Mutex()

    override fun quote(
        item: PrintedItem,
        address: MailingAddress,
    ): Quote {
        val price =
            when (item) {
                is PrintedItem.Postcard -> if (address.isUnitedStates) CARD_HOME_CENTS else CARD_ABROAD_CENTS
                is PrintedItem.Stickers -> sheetsPrice(item.product.pageCount, address)
                is PrintedItem.Book -> bookPrice(item.book.pages.size, address)
            }
        val taxRate = if (address.isUnitedStates) SAMPLE_TAX_RATES[address.region] ?: 0 else 0
        return Quote(items = Price(price), tax = Price((price * taxRate + HALF_CENT) / TEN_THOUSAND))
    }

    private fun sheetsPrice(
        sheets: Int,
        address: MailingAddress,
    ): Int = if (sheets == 0) 0 else SHEETS_BASE_CENTS + SHEET_CENTS * sheets + if (address.isUnitedStates) 0 else SHEETS_ABROAD_CENTS

    private fun bookPrice(
        pages: Int,
        address: MailingAddress,
    ): Int {
        if (pages == 0) return 0
        val morePages = (pages - BOOK_PAGES_INCLUDED).coerceAtLeast(0)
        return BOOK_CENTS + morePages * BOOK_PAGE_CENTS + if (address.isUnitedStates) 0 else BOOK_ABROAD_CENTS
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeOrders(): Flow<List<PrintOrder>> =
        orders
            .onStart { changes.withLock { loaded() } }
            .transformLatest { all ->
                if (all == null) return@transformLatest
                while (true) {
                    val now = clock.now()
                    emit(all.asReversed().map { it.at(now, timeZone()) })
                    val next = all.mapNotNull { it.nextChangeAfter(now, timeZone()) }.minOrNull() ?: break
                    delay((next - now).coerceAtLeast(1.seconds))
                }
            }.distinctUntilChanged()

    override suspend fun submit(request: PrintRequest): SubmitResult {
        delay(ANSWER_TIME)
        return changes.withLock {
            val placed = loaded().filter { it.requestId == request.id }
            if (placed.isNotEmpty()) SubmitResult.Accepted(placed.map { it.at(clock.now(), timeZone()) }) else place(request)
        }
    }

    private suspend fun place(request: PrintRequest): SubmitResult {
        val people = request.recipients
        if (people.isEmpty() || !request.file.isPdf()) {
            Napier.e("The print file or the recipients are missing")
            return SubmitResult.Failed
        }
        people.find { it.hasZip(PretendZip.UNKNOWN) }?.let { return SubmitResult.UnknownAddress(it) }
        people.find { it.hasZip(PretendZip.NEEDS_UNIT) && it.line2.isBlank() && !it.hasNoUnit }?.let { return SubmitResult.NeedsUnit(it) }
        if (request.payment.id == DECLINED_METHOD) return SubmitResult.Declined
        val now = clock.now()
        val new =
            people.map { person ->
                PretendOrder(
                    id = Uuid.random(),
                    requestId = request.id,
                    recipient = person,
                    item = request.item,
                    quote = quote(request.item, person),
                    payment = request.payment,
                    startedAt = now,
                )
            }
        keep(loaded() + new)
        return SubmitResult.Accepted(new.map { it.at(now, timeZone()) })
    }

    override suspend fun cancel(orderId: Uuid): Boolean = change(orderId, PrintStatus.Open) { it.copy(isCancelled = true) }

    override suspend fun changeAddress(
        orderId: Uuid,
        address: MailingAddress,
    ): Boolean =
        change(orderId, PrintStatus.Open, PrintStatus.Returned) {
            // Without this, a returned order sent to a new address would start over as if it were just ordered.
            val isReturned = it.status(clock.now(), timeZone()) == PrintStatus.Returned
            it.copy(
                recipient = address,
                startedAt = if (isReturned) clock.now() else it.startedAt,
                isAgain = isReturned,
            )
        }

    override suspend fun printAgain(orderId: Uuid): Boolean =
        change(orderId, PrintStatus.Returned, PrintStatus.Arrived) { it.copy(startedAt = clock.now(), isAgain = true) }

    override suspend fun refund(orderId: Uuid): Boolean = change(orderId, PrintStatus.Arrived) { it.copy(isRefunded = true) }

    /** Changes an order that is in one of [allowed], and says whether it was. */
    private suspend fun change(
        orderId: Uuid,
        vararg allowed: PrintStatus,
        change: (PretendOrder) -> PretendOrder,
    ): Boolean =
        changes.withLock {
            val all = loaded()
            val order = all.find { it.id == orderId } ?: return false
            if (order.status(clock.now(), timeZone()) !in allowed) return false
            keep(all.map { if (it.id == orderId) change(it) else it })
            true
        }

    private suspend fun loaded(): List<PretendOrder> =
        orders.value ?: PretendOrderCodec.decode(store.read().orEmpty()).also { orders.value = it }

    private suspend fun keep(all: List<PretendOrder>) {
        val newest = all.takeLast(PretendOrderCodec.MAX_ORDERS)
        store.write(PretendOrderCodec.encode(newest))
        orders.value = newest
    }

    private fun MailingAddress.hasZip(zip: String): Boolean = isUnitedStates && postalCode == zip

    private companion object {
        const val CARD_HOME_CENTS = 200
        const val CARD_ABROAD_CENTS = 350
        const val SHEETS_BASE_CENTS = 400
        const val SHEET_CENTS = 800
        const val SHEETS_ABROAD_CENTS = 400
        const val BOOK_CENTS = 3_900
        const val BOOK_PAGES_INCLUDED = 40
        const val BOOK_PAGE_CENTS = 50
        const val BOOK_ABROAD_CENTS = 1_200
        const val DECLINED_METHOD = "test-declined"

        /** Made-up tax in hundredths of a percent, so a receipt can be seen with and without it. */
        val SAMPLE_TAX_RATES = mapOf("CA" to 725, "NY" to 800, "TX" to 625)
        const val TEN_THOUSAND = 10_000
        const val HALF_CENT = 5_000
        val ANSWER_TIME = 900.milliseconds
    }
}

private fun ByteArray.isPdf(): Boolean = size > PDF_START.size && PDF_START.indices.all { this[it] == PDF_START[it] }

private val PDF_START = "%PDF".encodeToByteArray()
