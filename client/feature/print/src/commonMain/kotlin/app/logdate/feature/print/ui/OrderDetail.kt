@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.order.PrinterInfo
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.util.toReadableDateShort
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_arrived
import logdate.client.feature.print.generated.resources.print_arrives_sentence
import logdate.client.feature.print.generated.resources.print_cancel_order
import logdate.client.feature.print.generated.resources.print_cancelled
import logdate.client.feature.print.generated.resources.print_change_address
import logdate.client.feature.print.generated.resources.print_choose_fix
import logdate.client.feature.print.generated.resources.print_included
import logdate.client.feature.print.generated.resources.print_mail_again
import logdate.client.feature.print.generated.resources.print_mailing_again
import logdate.client.feature.print.generated.resources.print_mails_on
import logdate.client.feature.print.generated.resources.print_next
import logdate.client.feature.print.generated.resources.print_not_charged
import logdate.client.feature.print.generated.resources.print_on_its_way
import logdate.client.feature.print.generated.resources.print_open_detail
import logdate.client.feature.print.generated.resources.print_order_again
import logdate.client.feature.print.generated.resources.print_order_changed
import logdate.client.feature.print.generated.resources.print_order_number
import logdate.client.feature.print.generated.resources.print_paid_with
import logdate.client.feature.print.generated.resources.print_postage_label
import logdate.client.feature.print.generated.resources.print_postcards
import logdate.client.feature.print.generated.resources.print_price
import logdate.client.feature.print.generated.resources.print_printed_by
import logdate.client.feature.print.generated.resources.print_printing_now
import logdate.client.feature.print.generated.resources.print_printing_starts
import logdate.client.feature.print.generated.resources.print_receipt
import logdate.client.feature.print.generated.resources.print_refund
import logdate.client.feature.print.generated.resources.print_refund_detail
import logdate.client.feature.print.generated.resources.print_refunded_amount
import logdate.client.feature.print.generated.resources.print_refunded_detail
import logdate.client.feature.print.generated.resources.print_report_problem
import logdate.client.feature.print.generated.resources.print_reprint
import logdate.client.feature.print.generated.resources.print_reprint_detail
import logdate.client.feature.print.generated.resources.print_returned
import logdate.client.feature.print.generated.resources.print_returned_detail
import logdate.client.feature.print.generated.resources.print_save_address
import logdate.client.feature.print.generated.resources.print_tax
import logdate.client.feature.print.generated.resources.print_test_note
import logdate.client.feature.print.generated.resources.print_what_wrong
import logdate.client.feature.print.generated.resources.print_wrong_damaged
import logdate.client.feature.print.generated.resources.print_wrong_missing
import logdate.client.feature.print.generated.resources.print_wrong_other
import logdate.client.feature.print.generated.resources.print_wrong_print
import logdate.client.ui.generated.resources.common_back
import logdate.client.ui.generated.resources.common_close
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Everything someone can do with their orders. */
internal class OrderActions(
    val onBack: () -> Unit,
    val onOpen: (PrintOrder) -> Unit,
    val onCancel: () -> Unit,
    val onEditAddress: () -> Unit,
    val onEditForm: (MailingAddress) -> Unit,
    val onSaveAddress: () -> Unit,
    val onMailAgain: () -> Unit,
    val onReport: () -> Unit,
    val onChooseProblem: (OrderProblem) -> Unit,
    val onNext: () -> Unit,
    val onChooseFix: (OrderFix) -> Unit,
    val onApplyFix: () -> Unit,
    val onReceipt: () -> Unit,
    val onOrderAgain: (PrintOrder) -> Unit,
)

/** Where [order] is now and what can be done about it, or the page opened from there. */
@Composable
internal fun OrderPanel(
    state: OrdersState,
    order: PrintOrder,
    actions: OrderActions,
) {
    ContentSwap(state, contentKey = { it.page }) { shown ->
        when (shown.page) {
            OrderPage.Overview -> {
                PanelSection { Overview(shown, order, actions) }
            }

            OrderPage.Address -> {
                PanelSection {
                    Headline(stringResource(Res.string.print_change_address), detail = null)
                    AddressForm(shown.form, actions.onEditForm, shown.showsFormProblems)
                }
            }

            OrderPage.Problem -> {
                PanelSection { Problems(shown.problem, actions.onChooseProblem) }
            }

            OrderPage.Fix -> {
                PanelSection { Fixes(shown.fix, order, actions.onChooseFix) }
            }

            OrderPage.Receipt -> {
                PanelSection { Receipt(order, shown.printer) }
            }
        }
    }
}

@Composable
private fun Overview(
    state: OrdersState,
    order: PrintOrder,
    actions: OrderActions,
) {
    Presence(visible = state.isStale) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_order_changed), detail = null)
    }
    val (title, detail) = order.headline()
    ContentSwap(title) { Headline(it, detail) }
    Presence(visible = order.status == PrintStatus.Returned) {
        val address = state.corrected ?: order.recipient
        ChangeRow(icon = null, address.name, actions.onEditAddress, detail = address.lines().joinToString("\n"))
    }
    Presence(value = order.track().takeIf { it.isNotEmpty() }) { OrderTrack(it) }
    Column {
        Presence(
            visible = order.status == PrintStatus.Open,
        ) { OpenRow(stringResource(Res.string.print_change_address), actions.onEditAddress) }
        Presence(
            visible = order.status == PrintStatus.Arrived,
        ) { OpenRow(stringResource(Res.string.print_report_problem), actions.onReport) }
        OpenRow(stringResource(Res.string.print_receipt), actions.onReceipt)
    }
}

/** What is going on with an order, in a few words, and a sentence more. */
@Composable
private fun PrintOrder.headline(): Pair<String, String?> =
    when (status) {
        PrintStatus.Open -> {
            stringResource(Res.string.print_printing_starts, run.printsAt.clockTime()) to stringResource(Res.string.print_open_detail)
        }

        PrintStatus.Printing -> {
            stringResource(if (run.isAgain) Res.string.print_mailing_again else Res.string.print_printing_now) to
                stringResource(Res.string.print_mails_on, run.mailsOn.toReadableDateShort())
        }

        PrintStatus.Mailed -> {
            stringResource(Res.string.print_on_its_way) to
                stringResource(
                    Res.string.print_arrives_sentence,
                    run.arrivesFrom.toReadableDateShort(),
                    run.arrivesTo.toReadableDateShort(),
                )
        }

        PrintStatus.Arrived -> {
            stringResource(Res.string.print_arrived) to null
        }

        PrintStatus.Returned -> {
            stringResource(Res.string.print_returned, recipient.shortName) to stringResource(Res.string.print_returned_detail)
        }

        PrintStatus.Cancelled -> {
            stringResource(Res.string.print_cancelled) to stringResource(Res.string.print_not_charged)
        }

        PrintStatus.Refunded -> {
            stringResource(Res.string.print_refunded_amount, quote.total.amount) to stringResource(Res.string.print_refunded_detail)
        }
    }

/** A line that opens another page of the order. */
@Composable
private fun OpenRow(
    label: String,
    onClick: () -> Unit,
) {
    Column {
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().clickableButton(onClick = onClick).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Problems(
    chosen: OrderProblem?,
    onChoose: (OrderProblem) -> Unit,
) {
    Headline(stringResource(Res.string.print_what_wrong), detail = null)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OrderProblem.entries.forEachIndexed { index, problem ->
            ChoiceRow(
                title =
                    stringResource(
                        when (problem) {
                            OrderProblem.Missing -> Res.string.print_wrong_missing
                            OrderProblem.Damaged -> Res.string.print_wrong_damaged
                            OrderProblem.BadPrint -> Res.string.print_wrong_print
                            OrderProblem.Other -> Res.string.print_wrong_other
                        },
                    ),
                detail = null,
                isChosen = problem == chosen,
                index = index,
                count = OrderProblem.entries.size,
                modifier = Modifier.selectable(selected = problem == chosen, role = Role.RadioButton) { onChoose(problem) },
            )
        }
    }
}

@Composable
private fun Fixes(
    chosen: OrderFix,
    order: PrintOrder,
    onChoose: (OrderFix) -> Unit,
) {
    Headline(stringResource(Res.string.print_choose_fix), detail = null)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OrderFix.entries.forEachIndexed { index, fix ->
            val isReprint = fix == OrderFix.Reprint
            ChoiceRow(
                title =
                    if (isReprint) {
                        stringResource(
                            Res.string.print_reprint,
                        )
                    } else {
                        stringResource(Res.string.print_refund, order.quote.total.amount)
                    },
                detail =
                    if (isReprint) {
                        stringResource(
                            Res.string.print_reprint_detail,
                        )
                    } else {
                        stringResource(Res.string.print_refund_detail, order.payment.name)
                    },
                isChosen = fix == chosen,
                index = index,
                count = OrderFix.entries.size,
                modifier = Modifier.selectable(selected = fix == chosen, role = Role.RadioButton) { onChoose(fix) },
            )
        }
    }
}

@Composable
private fun Receipt(
    order: PrintOrder,
    printer: PrinterInfo,
) {
    Headline(stringResource(Res.string.print_receipt), detail = null)
    DetailRow(stringResource(Res.string.print_order_number), order.number)
    DetailRow(pluralStringResource(Res.plurals.print_postcards, 1, 1), stringResource(Res.string.print_price, order.quote.items.amount))
    DetailRow(stringResource(Res.string.print_postage_label), stringResource(Res.string.print_included))
    DetailRow(stringResource(Res.string.print_tax), stringResource(Res.string.print_price, order.quote.tax.amount))
    TotalRow(order.quote.total)
    DetailRow(stringResource(Res.string.print_paid_with), order.payment.name)
    DetailRow(stringResource(Res.string.print_printed_by), printer.name)
    Presence(visible = printer.isPretend) { Hint(stringResource(Res.string.print_test_note)) }
}

/** The buttons that go with the page [OrderPanel] shows. */
@Composable
internal fun OrderButtons(
    state: OrdersState,
    order: PrintOrder,
    actions: OrderActions,
) {
    ContentSwap(state.page) { page ->
        when (page) {
            OrderPage.Overview -> {
                OverviewButton(state, order, actions)
            }

            OrderPage.Address -> {
                ButtonColumn {
                    MainAction(stringResource(Res.string.print_save_address), actions.onSaveAddress, enabled = !state.isBusy)
                    QuietAction(stringResource(UiRes.string.common_back), actions.onBack)
                }
            }

            OrderPage.Problem -> {
                ButtonColumn {
                    MainAction(stringResource(Res.string.print_next), actions.onNext, enabled = state.problem != null)
                    QuietAction(stringResource(UiRes.string.common_back), actions.onBack)
                }
            }

            OrderPage.Fix -> {
                ButtonColumn {
                    MainAction(stringResource(UiRes.string.common_done), actions.onApplyFix, enabled = !state.isBusy)
                    QuietAction(stringResource(UiRes.string.common_back), actions.onBack)
                }
            }

            OrderPage.Receipt -> {
                MainAction(stringResource(UiRes.string.common_close), actions.onBack)
            }
        }
    }
}

/** The one thing to do about a card in its current state. A card on its way has none. */
@Composable
private fun OverviewButton(
    state: OrdersState,
    order: PrintOrder,
    actions: OrderActions,
) {
    ContentSwap(order.status, Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { status ->
        when (status) {
            PrintStatus.Open -> {
                QuietAction(stringResource(Res.string.print_cancel_order), actions.onCancel, enabled = !state.isBusy)
            }

            PrintStatus.Returned -> {
                MainAction(stringResource(Res.string.print_mail_again), actions.onMailAgain, enabled = !state.isBusy)
            }

            PrintStatus.Arrived, PrintStatus.Cancelled, PrintStatus.Refunded -> {
                MainAction(stringResource(Res.string.print_order_again), { actions.onOrderAgain(order) })
            }

            PrintStatus.Printing, PrintStatus.Mailed -> { }
        }
    }
}

@Composable
private fun ButtonColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
