package app.logdate.feature.print.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintProvider
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.order.PrinterInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** What is shown of the open order. */
enum class OrderPage { Overview, Address, Problem, Fix, Receipt }

/** What someone says went wrong with a card that arrived, or that should have. */
enum class OrderProblem { Missing, Damaged, BadPrint, Other }

/** What is done about an [OrderProblem]. */
enum class OrderFix { Reprint, Refund }

/**
 * Everything the orders screen shows.
 *
 * @property orders Newest first, or null until they have been read.
 * @property openId The order someone opened, or null while they look at the list.
 * @property corrected A new address for a returned card, kept until it is mailed again.
 * @property isStale Whether the last change came too late, because the order had already moved on.
 */
data class OrdersState(
    val printer: PrinterInfo,
    val orders: List<PrintOrder>? = null,
    val openId: Uuid? = null,
    val page: OrderPage = OrderPage.Overview,
    val form: MailingAddress = MailingAddress(),
    val showsFormProblems: Boolean = false,
    val corrected: MailingAddress? = null,
    val problem: OrderProblem? = null,
    val fix: OrderFix = OrderFix.Reprint,
    val isBusy: Boolean = false,
    val isStale: Boolean = false,
) {
    val open: PrintOrder? get() = orders?.find { it.id == openId }

    /** The order to show beside the list, where there is room for both. */
    val openOrNewest: PrintOrder? get() = open ?: orders?.firstOrNull()
}

/** Shows what was ordered, and changes it as far as the printer still allows. */
class OrdersViewModel(
    private val printer: PrintProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(OrdersState(printer.info))
    val state: StateFlow<OrdersState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            printer.observeOrders().collect { orders -> _state.update { it.copy(orders = orders) } }
        }
    }

    fun open(order: PrintOrder) = _state.update { OrdersState(it.printer, it.orders, openId = order.id) }

    /** Goes back one page, or to the list. Returns false when there is nowhere to go, so the screen should close. */
    fun back(): Boolean {
        val current = _state.value
        when {
            current.page == OrderPage.Fix -> show(OrderPage.Problem)
            current.page != OrderPage.Overview -> show(OrderPage.Overview)
            current.openId != null -> _state.update { OrdersState(it.printer, it.orders) }
            else -> return false
        }
        return true
    }

    private fun show(page: OrderPage) = _state.update { it.copy(page = page, isStale = false) }

    fun showReceipt() = show(OrderPage.Receipt)

    fun showProblem() = _state.update { it.copy(page = OrderPage.Problem, problem = null, fix = OrderFix.Reprint, isStale = false) }

    fun chooseProblem(problem: OrderProblem) = _state.update { it.copy(problem = problem) }

    fun showFix() = _state.update { if (it.problem == null) it else it.copy(page = OrderPage.Fix) }

    fun chooseFix(fix: OrderFix) = _state.update { it.copy(fix = fix) }

    fun showAddress() =
        _state.update {
            val order = it.openOrNewest ?: return@update it
            it.copy(page = OrderPage.Address, form = it.corrected ?: order.recipient, showsFormProblems = false, isStale = false)
        }

    fun editForm(address: MailingAddress) = _state.update { it.copy(form = address) }

    /** Sends the card to the address in the form. A returned one waits for [mailAgain], because that is when it goes out. */
    fun saveAddress() {
        val current = _state.value
        val order = current.openOrNewest ?: return
        val address = current.form.completed()
        when {
            address == null -> _state.update { it.copy(showsFormProblems = true) }
            order.status == PrintStatus.Returned -> _state.update { it.copy(page = OrderPage.Overview, corrected = address) }
            else -> change("Could not change the address") { printer.changeAddress(order.id, address) }
        }
    }

    fun cancel() = withOrder { order -> change("Could not cancel the order") { printer.cancel(order.id) } }

    fun mailAgain() =
        withOrder { order ->
            val address = _state.value.corrected
            change("Could not mail the order again") {
                if (address == null) printer.printAgain(order.id) else printer.changeAddress(order.id, address)
            }
        }

    fun applyFix() =
        withOrder { order ->
            when (_state.value.fix) {
                OrderFix.Reprint -> change("Could not reprint the order") { printer.printAgain(order.id) }
                OrderFix.Refund -> change("Could not refund the order") { printer.refund(order.id) }
            }
        }

    private fun withOrder(action: (PrintOrder) -> Unit) {
        _state.value.openOrNewest?.let(action)
    }

    private fun change(
        failure: String,
        action: suspend () -> Boolean,
    ) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, isStale = false) }
        viewModelScope.launch {
            val isDone = attempt(failure, action) ?: false
            _state.update { it.copy(isBusy = false, isStale = !isDone, page = OrderPage.Overview, corrected = null) }
        }
    }
}
