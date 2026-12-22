@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ErrorOutline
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.card.FrontStyle
import app.logdate.feature.print.card.MessageStyle
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.Quote
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.step.MorphShape
import app.logdate.ui.theme.Spacing
import coil3.compose.AsyncImage
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_add
import logdate.client.feature.print.generated.resources.print_canvas_front
import logdate.client.feature.print.generated.resources.print_caption
import logdate.client.feature.print.generated.resources.print_change
import logdate.client.feature.print.generated.resources.print_contacts
import logdate.client.feature.print.generated.resources.print_declined
import logdate.client.feature.print.generated.resources.print_declined_detail
import logdate.client.feature.print.generated.resources.print_edge_to_edge
import logdate.client.feature.print.generated.resources.print_framed
import logdate.client.feature.print.generated.resources.print_handwritten
import logdate.client.feature.print.generated.resources.print_included
import logdate.client.feature.print.generated.resources.print_message
import logdate.client.feature.print.generated.resources.print_message_hint
import logdate.client.feature.print.generated.resources.print_message_long
import logdate.client.feature.print.generated.resources.print_needs_unit
import logdate.client.feature.print.generated.resources.print_needs_unit_detail
import logdate.client.feature.print.generated.resources.print_new_address
import logdate.client.feature.print.generated.resources.print_no_contact
import logdate.client.feature.print.generated.resources.print_no_unit
import logdate.client.feature.print.generated.resources.print_not_saved
import logdate.client.feature.print.generated.resources.print_not_sent
import logdate.client.feature.print.generated.resources.print_not_sent_detail
import logdate.client.feature.print.generated.resources.print_optional
import logdate.client.feature.print.generated.resources.print_pay_with
import logdate.client.feature.print.generated.resources.print_people_count
import logdate.client.feature.print.generated.resources.print_photo
import logdate.client.feature.print.generated.resources.print_photo_number
import logdate.client.feature.print.generated.resources.print_postage_label
import logdate.client.feature.print.generated.resources.print_postcards
import logdate.client.feature.print.generated.resources.print_price
import logdate.client.feature.print.generated.resources.print_privacy
import logdate.client.feature.print.generated.resources.print_reposition
import logdate.client.feature.print.generated.resources.print_send_to
import logdate.client.feature.print.generated.resources.print_small_photo
import logdate.client.feature.print.generated.resources.print_tax
import logdate.client.feature.print.generated.resources.print_test_note
import logdate.client.feature.print.generated.resources.print_to
import logdate.client.feature.print.generated.resources.print_typed
import logdate.client.feature.print.generated.resources.print_unit
import logdate.client.feature.print.generated.resources.print_unit_example
import logdate.client.feature.print.generated.resources.print_unknown_address
import logdate.client.ui.generated.resources.common_cancel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Which picture is on the front, and how. */
@Composable
internal fun FrontPanel(
    state: PostcardMailState,
    printsSoft: Boolean,
    onChoosePhoto: (CardPhoto) -> Unit,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
) {
    val draft = state.draft
    Presence(visible = state.photos.size > 1) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            SectionLabel(stringResource(Res.string.print_photo))
            PhotoStrip(state.photos, draft.photoUri, onChoosePhoto)
        }
    }
    ContentSwap(draft.isFinished) { isFinished ->
        if (isFinished) {
            Hint(stringResource(Res.string.print_canvas_front))
        } else {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
                JoinedChoice(
                    options = listOf(FrontStyle.EdgeToEdge, FrontStyle.Framed),
                    selected = draft.style,
                    label = { stringResource(if (it == FrontStyle.Framed) Res.string.print_framed else Res.string.print_edge_to_edge) },
                    onSelect = { style -> onEdit { it.copy(style = style) } },
                )
                FilledTextField(
                    value = draft.caption,
                    onValueChange = { caption -> onEdit { it.copy(caption = caption) } },
                    label = { Text(stringResource(Res.string.print_caption)) },
                    placeholder = { Text(stringResource(Res.string.print_optional)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                ContentSwap(printsSoft) {
                    Hint(stringResource(if (it) Res.string.print_small_photo else Res.string.print_reposition))
                }
            }
        }
    }
}

@Composable
private fun PhotoStrip(
    photos: List<CardPhoto>,
    chosenUri: String,
    onChoose: (CardPhoto) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        itemsIndexed(photos, key = { _, photo -> photo.uri }) { index, photo ->
            val isChosen = photo.uri == chosenUri
            val corner by animateDpAsState(
                if (isChosen) 26.dp else 14.dp,
                MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "Photo corner",
            )
            val ring by animateDpAsState(if (isChosen) 2.dp else 0.dp, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Photo ring")
            val ringColor = MaterialTheme.colorScheme.primary
            AsyncImage(
                model = photo.uri,
                contentDescription = photo.altText.ifBlank { stringResource(Res.string.print_photo_number, index + 1) },
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .size(ThumbSize)
                        .then(if (ring > 0.dp) Modifier.border(ring, ringColor, RoundedCornerShape(corner)) else Modifier)
                        .padding(ring * 2)
                        .clip(RoundedCornerShape((corner - ring * 2).coerceAtLeast(0.dp)))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(selected = isChosen, role = Role.RadioButton) { onChoose(photo) },
            )
        }
    }
}

/** The message, and what it looks like it was written with. */
@Composable
internal fun BackPanel(
    draft: PostcardDraft,
    fits: Boolean,
    onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
) {
    FilledTextField(
        value = draft.message,
        onValueChange = { message -> onEdit { it.copy(message = message) } },
        label = { Text(stringResource(Res.string.print_message)) },
        placeholder = { Text(stringResource(Res.string.print_message_hint)) },
        isError = !fits,
        supportingText = if (fits) null else ({ Text(stringResource(Res.string.print_message_long)) }),
        singleLine = false,
        minLines = 4,
        maxLines = 10,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
    JoinedChoice(
        options = MessageStyle.entries,
        selected = draft.messageStyle,
        label = { stringResource(if (it == MessageStyle.Handwritten) Res.string.print_handwritten else Res.string.print_typed) },
        onSelect = { style -> onEdit { it.copy(messageStyle = style) } },
    )
}

/** Who the card goes to. */
@Composable
internal fun AddressPanel(
    state: PostcardMailState,
    actions: AddressActions,
) {
    Presence(value = (state.notice as? PostcardNotice.UnknownAddress)) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_unknown_address, it.name), detail = null)
    }
    Presence(visible = state.notice == PostcardNotice.NoContact) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_no_contact), detail = null)
    }
    SectionLabel(stringResource(Res.string.print_send_to))
    Presence(visible = state.people.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            state.people.forEachIndexed { index, person ->
                PersonRow(person, person in state.draft.recipients, index, state.people.size) { actions.onToggle(person) }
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

/** What it costs, how to pay, and who gets to see it. A question from the printer or the bank comes first. */
@Composable
internal fun ReviewPanel(
    state: PostcardMailState,
    onAnswerUnit: (String?) -> Unit,
    onChangePayment: () -> Unit,
    onChoosePayment: (PaymentMethod) -> Unit,
) {
    Presence(value = (state.notice as? PostcardNotice.NeedsUnit)) { UnitQuestion(it.address, onAnswerUnit) }
    Presence(value = (state.notice as? PostcardNotice.Declined)) {
        NoticeCard(
            Icons.Outlined.ErrorOutline,
            stringResource(Res.string.print_declined, it.method.name),
            stringResource(Res.string.print_declined_detail),
        )
    }
    Presence(visible = state.notice == PostcardNotice.NotSent) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_not_sent), stringResource(Res.string.print_not_sent_detail))
    }
    Presence(visible = state.notice == PostcardNotice.NotSaved) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_not_saved), detail = null)
    }
    ContentSwap(state.isChoosingPayment) { isChoosing ->
        if (isChoosing) {
            PaymentList(state.paymentMethods, state.payment, onChoosePayment)
        } else {
            Column(verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
                Presence(visible = state.notice !is PostcardNotice.NeedsUnit) { Amounts(state.draft.recipients, state.quote) }
                ChangeRow(Icons.Outlined.CreditCard, state.payment.name, onChangePayment)
                Hint(
                    if (state.printer.isPretend) {
                        stringResource(Res.string.print_test_note)
                    } else {
                        stringResource(Res.string.print_privacy, state.printer.name, state.printer.keepsFilesForDays)
                    },
                )
            }
        }
    }
}

@Composable
private fun Amounts(
    people: List<MailingAddress>,
    quote: Quote,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        DetailRow(
            stringResource(Res.string.print_to),
            if (people.size >
                NAMES_SHOWN
            ) {
                stringResource(Res.string.print_people_count, people.size)
            } else {
                people.joinToString(", ") { it.shortName }
            },
        )
        DetailRow(
            pluralStringResource(Res.plurals.print_postcards, people.size, people.size),
            stringResource(Res.string.print_price, quote.items.amount),
        )
        DetailRow(stringResource(Res.string.print_postage_label), stringResource(Res.string.print_included))
        DetailRow(stringResource(Res.string.print_tax), stringResource(Res.string.print_price, quote.tax.amount))
        TotalRow(quote.total)
    }
}

/** One thing that is already chosen, contained, with a way to change it. */
@Composable
internal fun ChangeRow(
    icon: ImageVector?,
    title: String,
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
                Presence(value = detail) { Text(it, style = MaterialTheme.typography.bodyLarge) }
            }
            QuietAction(stringResource(Res.string.print_change), onChange)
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

private val ThumbSize = 76.dp
private const val NAMES_SHOWN = 3
private const val UNIT_MAX = 12
