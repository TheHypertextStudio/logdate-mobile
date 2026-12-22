@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintedItem
import app.logdate.feature.print.order.Quote
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.step.MorphShape
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_add
import logdate.client.feature.print.generated.resources.print_change
import logdate.client.feature.print.generated.resources.print_change_address
import logdate.client.feature.print.generated.resources.print_change_card
import logdate.client.feature.print.generated.resources.print_contacts
import logdate.client.feature.print.generated.resources.print_declined
import logdate.client.feature.print.generated.resources.print_declined_detail
import logdate.client.feature.print.generated.resources.print_included
import logdate.client.feature.print.generated.resources.print_needs_unit
import logdate.client.feature.print.generated.resources.print_needs_unit_detail
import logdate.client.feature.print.generated.resources.print_new_address
import logdate.client.feature.print.generated.resources.print_no_contact
import logdate.client.feature.print.generated.resources.print_no_unit
import logdate.client.feature.print.generated.resources.print_not_saved
import logdate.client.feature.print.generated.resources.print_not_sent
import logdate.client.feature.print.generated.resources.print_not_sent_detail
import logdate.client.feature.print.generated.resources.print_pay_with
import logdate.client.feature.print.generated.resources.print_people_count
import logdate.client.feature.print.generated.resources.print_price
import logdate.client.feature.print.generated.resources.print_send_to
import logdate.client.feature.print.generated.resources.print_tax
import logdate.client.feature.print.generated.resources.print_test_note
import logdate.client.feature.print.generated.resources.print_unit
import logdate.client.feature.print.generated.resources.print_unit_example
import logdate.client.feature.print.generated.resources.print_unknown_address
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Who it goes to. */
@Composable
internal fun AddressPanel(
    state: PrintFlowState<*>,
    actions: AddressActions,
) {
    Presence(value = (state.notice as? PrintNotice.UnknownAddress)) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_unknown_address, it.name), detail = null)
    }
    Presence(visible = state.notice == PrintNotice.NoContact) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_no_contact), detail = null)
    }
    SectionLabel(stringResource(Res.string.print_send_to))
    Presence(visible = state.people.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            state.people.forEachIndexed { index, person ->
                PersonRow(person, person in state.recipients, index, state.people.size) { actions.onToggle(person) }
            }
        }
    }
    ContentSwap(state.form, contentKey = { it != null }) { form ->
        if (form != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                AddressForm(form, actions.onEditForm, state.showsFormProblems)
                Row(horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                    TonalAction(stringResource(Res.string.print_add), actions.onAdd, enabled = !form.isBlank)
                    ContactsAction(actions.onContacts)
                    Presence(visible = state.people.isNotEmpty(), axis = PresenceAxis.Horizontal) {
                        QuietAction(stringResource(UiRes.string.common_cancel), actions.onCloseForm)
                    }
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TonalAction(stringResource(Res.string.print_new_address), actions.onNew, icon = Icons.Outlined.Add)
                ContactsAction(actions.onContacts)
            }
        }
    }
}

@Composable
private fun ContactsAction(onClick: (() -> Unit)?) {
    Presence(value = onClick) { TonalAction(stringResource(Res.string.print_contacts), it, icon = Icons.Outlined.PeopleOutline) }
}

/** @property onContacts opens the system's contact picker, or null where there is none */
internal class AddressActions(
    val onToggle: (MailingAddress) -> Unit,
    val onNew: () -> Unit,
    val onContacts: (() -> Unit)?,
    val onEditForm: (MailingAddress) -> Unit,
    val onAdd: () -> Unit,
    val onCloseForm: () -> Unit,
)

@Composable
private fun PersonRow(
    person: MailingAddress,
    isChosen: Boolean,
    index: Int,
    count: Int,
    onToggle: () -> Unit,
) {
    ChoiceRow(
        title = person.name,
        detail = person.lines().joinToString(", "),
        isChosen = isChosen,
        index = index,
        count = count,
        modifier = Modifier.toggleable(value = isChosen, role = Role.Checkbox) { onToggle() },
    ) { PersonMark(person.name, isChosen) }
}

/** A row of a joined list. The chosen one takes the picture's color and rounds off. */
@Composable
internal fun ChoiceRow(
    title: String,
    detail: String?,
    isChosen: Boolean,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shape = joinedRowShape(index, count, isChosen)
    Surface(
        shape = shape,
        color = if (isChosen) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (isChosen) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier.heightIn(min = 64.dp).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Presence(
                    value = detail,
                ) { Text(it, style = MaterialTheme.typography.bodyMedium.asWritten(), color = colors.onSurfaceVariant) }
            }
        }
    }
}

/** A person's first letter in a circle, which becomes a scalloped check once they are chosen. */
@Composable
private fun PersonMark(
    name: String,
    isChosen: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(if (isChosen) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "Person mark")
    val morph = remember { Morph(MaterialShapes.Circle.normalized(), MaterialShapes.Cookie9Sided.normalized()) }
    Box(
        Modifier
            .size(44.dp)
            .background(
                if (isChosen) colors.primary else colors.surfaceContainerHighest,
                MorphShape(morph, progress.coerceIn(0f, 1f)),
            ),
        contentAlignment = Alignment.Center,
    ) {
        ContentSwap(isChosen, contentAlignment = Alignment.Center) { chosen ->
            if (chosen) {
                Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(20.dp), tint = colors.onPrimary)
            } else {
                Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** Who it goes to, what it costs, how to pay, and who gets to see it. A question from the printer or the bank comes first. */
@Composable
internal fun ReviewPanel(
    state: PrintFlowState<*>,
    onAnswerUnit: (String?) -> Unit,
    onChangeAddress: () -> Unit,
    onChangePayment: () -> Unit,
    onChoosePayment: (PaymentMethod) -> Unit,
) {
    Presence(value = (state.notice as? PrintNotice.NeedsUnit)) { UnitQuestion(it.address, onAnswerUnit) }
    Presence(value = (state.notice as? PrintNotice.Declined)) {
        NoticeCard(
            Icons.Outlined.ErrorOutline,
            stringResource(Res.string.print_declined, it.method.name),
            stringResource(Res.string.print_declined_detail),
        )
    }
    Presence(visible = state.notice == PrintNotice.NotSent) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_not_sent), stringResource(Res.string.print_not_sent_detail))
    }
    Presence(visible = state.notice == PrintNotice.NotSaved) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_not_saved), detail = null)
    }
    ContentSwap(state.isChoosingPayment) { isChoosing ->
        if (isChoosing) {
            PaymentList(state.paymentMethods, state.payment, onChoosePayment)
        } else {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
                Presence(visible = state.notice !is PrintNotice.NeedsUnit) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                        RecipientsRow(state.recipients, onChangeAddress)
                        Amounts(state.item, state.recipients.size, state.quote)
                    }
                }
                ChangeRow(
                    icon = Icons.Outlined.CreditCard,
                    title = state.payment.name,
                    changes = stringResource(Res.string.print_change_card),
                    onChange = onChangePayment,
                )
                Hint(
                    if (state.printer.isPretend) {
                        stringResource(Res.string.print_test_note)
                    } else {
                        stringResource(state.item.privacyNote, state.printer.name, state.printer.keepsFilesForDays)
                    },
                )
            }
        }
    }
}

/** Who it goes to: one person with the address, or several by name. */
@Composable
private fun RecipientsRow(
    people: List<MailingAddress>,
    onChange: () -> Unit,
) {
    val only = people.singleOrNull()
    ChangeRow(
        icon = Icons.Outlined.LocationOn,
        title =
            when {
                only != null -> only.name
                people.size > NAMES_SHOWN -> stringResource(Res.string.print_people_count, people.size)
                else -> people.joinToString(", ") { it.shortName }
            },
        changes = stringResource(Res.string.print_change_address),
        onChange = onChange,
        detail = only?.lines()?.joinToString(", "),
    )
}

@Composable
private fun Amounts(
    item: PrintedItem,
    people: Int,
    quote: Quote,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        DetailRow(
            item.contents(people),
            stringResource(Res.string.print_price, quote.items.amount),
        )
        DetailRow(stringResource(item.shippingLabel), stringResource(Res.string.print_included))
        DetailRow(stringResource(Res.string.print_tax), stringResource(Res.string.print_price, quote.tax.amount))
        TotalRow(quote.total)
    }
}

/**
 * One thing that is already chosen, contained, with a way to change it.
 *
 * @param changes what a screen reader calls the Change button, so two of them can be told apart
 */
@Composable
internal fun ChangeRow(
    icon: ImageVector?,
    title: String,
    changes: String,
    onChange: () -> Unit,
    detail: String? = null,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.heightIn(min = 60.dp).padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Presence(value = icon, axis = PresenceAxis.Horizontal) { Icon(it, contentDescription = null, Modifier.size(24.dp)) }
            Column(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Presence(value = detail) { Text(it, style = MaterialTheme.typography.bodyMedium.asWritten()) }
            }
            QuietAction(
                stringResource(Res.string.print_change),
                onChange,
                Modifier.semantics { contentDescription = changes },
            )
        }
    }
}

@Composable
private fun PaymentList(
    methods: List<PaymentMethod>,
    chosen: PaymentMethod,
    onChoose: (PaymentMethod) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        SectionLabel(stringResource(Res.string.print_pay_with))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            methods.forEachIndexed { index, method ->
                ChoiceRow(
                    title = method.name,
                    detail = method.detail,
                    isChosen = method == chosen,
                    index = index,
                    count = methods.size,
                    modifier = Modifier.selectable(selected = method == chosen, role = Role.RadioButton) { onChoose(method) },
                ) { Icon(Icons.Outlined.CreditCard, contentDescription = null) }
            }
        }
    }
}

@Composable
private fun UnitQuestion(
    address: MailingAddress,
    onAnswer: (String?) -> Unit,
) {
    var unit by rememberSaveable(address.name, address.line1) { mutableStateOf("") }
    NoticeCard(
        Icons.Outlined.ErrorOutline,
        stringResource(Res.string.print_needs_unit, address.shortName),
        stringResource(Res.string.print_needs_unit_detail, address.line1),
    ) {
        FilledTextField(
            value = unit,
            onValueChange = { unit = it.take(UNIT_MAX) },
            label = { Text(stringResource(Res.string.print_unit)) },
            placeholder = { Text(stringResource(Res.string.print_unit_example)) },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), itemVerticalAlignment = Alignment.CenterVertically) {
            TonalAction(stringResource(Res.string.print_add), { onAnswer(unit) }, enabled = unit.isNotBlank())
            QuietAction(stringResource(Res.string.print_no_unit), { onAnswer(null) })
        }
    }
}

/** Names and addresses run the way they are written, not the way the app does. */
internal fun TextStyle.asWritten() = copy(textDirection = TextDirection.Content)

private const val NAMES_SHOWN = 3
private const val UNIT_MAX = 12
