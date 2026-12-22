@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalLayoutDirection
import app.logdate.feature.print.card.BLURRY_DOTS_PER_INCH
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.loadCardPhoto
import app.logdate.feature.print.card.postcardFile
import app.logdate.feature.print.card.printedDotsPerInch
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.card.rememberPostcardPainter
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.photos.CardPhoto
import app.logdate.feature.print.theme.PrintTheme
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_cancel_order
import logdate.client.feature.print.generated.resources.print_cancel_until
import logdate.client.feature.print.generated.resources.print_cancelled
import logdate.client.feature.print.generated.resources.print_file_name
import logdate.client.feature.print.generated.resources.print_next
import logdate.client.feature.print.generated.resources.print_not_charged
import logdate.client.feature.print.generated.resources.print_order_placed
import logdate.client.feature.print.generated.resources.print_pay
import logdate.client.feature.print.generated.resources.print_paying
import logdate.client.feature.print.generated.resources.print_postcard_to
import logdate.client.feature.print.generated.resources.print_postcards_to
import logdate.client.feature.print.generated.resources.print_save_file
import logdate.client.feature.print.generated.resources.print_saved
import logdate.client.feature.print.generated.resources.print_step_address
import logdate.client.feature.print.generated.resources.print_step_back
import logdate.client.feature.print.generated.resources.print_step_front
import logdate.client.feature.print.generated.resources.print_step_of
import logdate.client.feature.print.generated.resources.print_step_review
import logdate.client.feature.print.generated.resources.print_too_late
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import logdate.client.ui.generated.resources.Res as UiRes

/** Makes a postcard from one picture and orders it. */
@Composable
internal fun PostcardMailScreen(
    start: PostcardStart,
    onClose: () -> Unit,
    viewModel: PostcardMailViewModel = koinViewModel { parametersOf(start) },
) {
    val state by viewModel.state.collectAsState()
    val makeFile = rememberFileMaker()
    val saveFile = rememberFileSaver { write -> viewModel.save(makeFile, write) }
    val pickContact = rememberAddressPicker(viewModel::useContact)
    val fileName = stringResource(Res.string.print_file_name)
    val photo = rememberCardPhoto(state.draft.photoUri)

    PostcardMailContent(
        state = state,
        photo = photo,
        sample = rememberPhotoSample(state.draft.photoUri),
        actions =
            remember(viewModel, makeFile, saveFile, pickContact, fileName, onClose) {
                PostcardActions(
                    onBack = { if (!viewModel.back()) onClose() },
                    onClose = onClose,
                    onNext = viewModel::next,
                    onEdit = viewModel::edit,
                    onChoosePhoto = viewModel::choosePhoto,
                    addresses =
                        AddressActions(
                            onToggle = viewModel::togglePerson,
                            onNew = viewModel::addPerson,
                            onContacts = pickContact,
                            onEditForm = viewModel::editForm,
                            onAdd = { viewModel.addFromForm() },
                            onCloseForm = viewModel::closeForm,
                        ),
                    onAnswerUnit = viewModel::answerUnit,
                    onChangePayment = viewModel::changePayment,
                    onChoosePayment = viewModel::choosePayment,
                    onPay = { viewModel.pay(makeFile) },
                    onSaveFile = saveFile?.let { save -> { save(fileName) } },
                    onCancelOrder = viewModel::cancelOrder,
                )
            },
    )
}

/** Everything someone can do on the postcard screens. */
internal class PostcardActions(
    val onBack: () -> Unit,
    val onClose: () -> Unit,
    val onNext: () -> Unit,
    val onEdit: ((PostcardDraft) -> PostcardDraft) -> Unit,
    val onChoosePhoto: (CardPhoto) -> Unit,
    val addresses: AddressActions,
    val onAnswerUnit: (String?) -> Unit,
    val onChangePayment: () -> Unit,
    val onChoosePayment: (PaymentMethod) -> Unit,
    val onPay: () -> Unit,
    val onSaveFile: (() -> Unit)?,
    val onCancelOrder: () -> Unit,
)

/** Draws print files from a full-size copy of the picture, away from the main thread. */
@Composable
internal fun rememberFileMaker(): suspend (PostcardDraft) -> ByteArray? {
    val context = LocalPlatformContext.current
    val direction = LocalLayoutDirection.current
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge, isForFile = true)
    return remember(context, direction, painter) {
        { draft ->
            loadCardPhoto(context, draft.photoUri, isForFile = true)?.let { photo ->
                withContext(Dispatchers.Default) { postcardFile(draft, photo, painter, direction) }
            }
        }
    }
}

/** @param sample a small copy of [photo] that its colors can be read from */
@Composable
internal fun PostcardMailContent(
    state: PostcardMailState,
    photo: Painter?,
    sample: Painter?,
    actions: PostcardActions,
) {
    val isPlaced = state.step == PostcardStep.Placed
    val isCancelled = isPlaced && state.orders.isNotEmpty() && state.orders.all { it.status == PrintStatus.Cancelled }
    val isBackFirst = state.step == PostcardStep.Back || state.step == PostcardStep.Address
    var isPreviewing by rememberSaveable { mutableStateOf(false) }
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
    val card =
        CardOnStage(
            draft = state.draft,
            photo = photo,
            painter = painter,
            addressLines = state.addressLines(),
            photoDescription =
                state.photos
                    .find { it.uri == state.draft.photoUri }
                    ?.altText
                    .orEmpty(),
        )
    val placePhoto: (
        (PhotoPlacement) -> PhotoPlacement,
    ) -> Unit = { change -> actions.onEdit { it.copy(placement = change(it.placement)) } }
    val haptics = rememberLogDateHaptics()
    LaunchedEffect(isPlaced) { if (isPlaced) haptics.saveSucceeded() }
    PlatformBackHandler(enabled = true, onBack = if (isPlaced) actions.onClose else actions.onBack)

    PrintTheme(sample) {
        Box(Modifier.fillMaxSize()) {
            PrintLayout(
                topBar = { PostcardTopBar(state, onBack = if (isPlaced) actions.onClose else actions.onBack, it) },
                stage = { modifier, room ->
                    PostcardStage(
                        card = card,
                        room = room,
                        modifier = modifier,
                        isBackFirst = isBackFirst,
                        isCelebrated = isPlaced && !isCancelled,
                        onPlace = placePhoto.takeIf { state.step == PostcardStep.Front && !state.draft.isFinished },
                    )
                },
                panel = { StepPanel(state, card, actions) },
                actions = { StepActions(state, isCancelled, actions, onPreview = { isPreviewing = true }) },
            )
            Presence(visible = isPreviewing, axis = PresenceAxis.Fade) {
                PostcardPreview(card, startsOnBack = isBackFirst, onClose = { isPreviewing = false })
            }
        }
    }
}

/** The name and address to show on the back: the first person picked, or the one being typed. */
private fun PostcardMailState.addressLines(): List<String> {
    val person = draft.recipients.firstOrNull() ?: form ?: return emptyList()
    return (listOf(person.name) + person.lines()).filter { it.isNotBlank() }
}

@Composable
private fun PostcardTopBar(
    state: PostcardMailState,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val people = state.draft.recipients
    val title =
        when (state.step) {
            PostcardStep.Front -> {
                stringResource(Res.string.print_step_front)
            }

            PostcardStep.Back -> {
                stringResource(Res.string.print_step_back)
            }

            PostcardStep.Address -> {
                stringResource(Res.string.print_step_address)
            }

            PostcardStep.Review -> {
                stringResource(Res.string.print_step_review)
            }

            PostcardStep.Placed -> {
                people.singleOrNull()?.let { stringResource(Res.string.print_postcard_to, it.shortName) }
                    ?: stringResource(Res.string.print_postcards_to, people.size)
            }
        }
    PrintTopBar(title, onBack, modifier) {
        Presence(visible = state.step != PostcardStep.Placed, axis = PresenceAxis.Fade) {
            BarNote(
                stringResource(
                    Res.string.print_step_of,
                    state.step.ordinal.coerceAtMost(PostcardStep.working.lastIndex) + 1,
                    PostcardStep.working.size,
                ),
            )
        }
    }
}

@Composable
private fun StepPanel(
    state: PostcardMailState,
    card: CardOnStage,
    actions: PostcardActions,
) {
    // Leaving a step keeps showing what it had, so only the step decides when the panel changes.
    ContentSwap(state, contentKey = { it.step }) { shown ->
        when (shown.step) {
            PostcardStep.Front -> {
                PanelSection { FrontPanel(shown, card.printsSoft(), actions.onChoosePhoto, actions.onEdit) }
            }

            PostcardStep.Back -> {
                PanelSection {
                    BackPanel(
                        shown.draft,
                        card.painter.fits(shown.draft.message, shown.draft.messageStyle),
                        actions.onEdit,
                    )
                }
            }

            PostcardStep.Address -> {
                PanelSection { AddressPanel(shown, actions.addresses) }
            }

            PostcardStep.Review -> {
                PanelSection { ReviewPanel(shown, actions.onAnswerUnit, actions.onChangePayment, actions.onChoosePayment) }
            }

            PostcardStep.Placed -> {
                PanelSection { PlacedPanel(shown) }
            }
        }
    }
}

private fun CardOnStage.printsSoft(): Boolean {
    val size = photo?.intrinsicSize ?: return false
    if (draft.isFinished || size.width.isNaN() || size.width <= 0f || size.height <= 0f) return false
    return printedDotsPerInch(draft.placement, draft.frontLayout(photo).photo, size.width, size.height) < BLURRY_DOTS_PER_INCH
}

@Composable
private fun PlacedPanel(state: PostcardMailState) {
    val order = state.orders.firstOrNull { it.status != PrintStatus.Cancelled } ?: state.orders.firstOrNull() ?: return
    val isCancelled = order.status == PrintStatus.Cancelled
    ContentSwap(isCancelled) {
        if (it) {
            Headline(stringResource(Res.string.print_cancelled), stringResource(Res.string.print_not_charged))
        } else {
            Headline(
                stringResource(Res.string.print_order_placed),
                stringResource(Res.string.print_cancel_until, order.run.printsAt.clockTime()).takeIf { order.status == PrintStatus.Open },
            )
        }
    }
    Presence(visible = state.notice == PostcardNotice.TooLateToCancel) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_too_late), detail = null)
    }
    Presence(value = order.track().takeIf { it.isNotEmpty() }) { OrderTrack(it) }
}

@Composable
private fun StepActions(
    state: PostcardMailState,
    isCancelled: Boolean,
    actions: PostcardActions,
    onPreview: () -> Unit,
) {
    val canCancel = state.step == PostcardStep.Placed && !isCancelled && state.orders.any { it.status == PrintStatus.Open }
    Presence(visible = canCancel) { QuietAction(stringResource(Res.string.print_cancel_order), actions.onCancelOrder) }
    val isPaying = state.work == PostcardWork.Paying
    MainAction(
        label =
            when {
                state.step == PostcardStep.Placed -> stringResource(UiRes.string.common_done)
                isPaying -> stringResource(Res.string.print_paying)
                state.step == PostcardStep.Review -> stringResource(Res.string.print_pay, state.quote.total.amount)
                else -> stringResource(Res.string.print_next)
            },
        onClick =
            when (state.step) {
                PostcardStep.Placed -> actions.onClose
                PostcardStep.Review -> actions.onPay
                else -> actions.onNext
            },
        enabled = if (state.step == PostcardStep.Review) state.canPay else state.canGoOn,
        isBusy = isPaying,
        onPreview = onPreview,
    )
    Presence(visible = state.step == PostcardStep.Review && actions.onSaveFile != null) {
        QuietAction(
            stringResource(if (state.notice == PostcardNotice.Saved) Res.string.print_saved else Res.string.print_save_file),
            onClick = { actions.onSaveFile?.invoke() },
            enabled = state.work == null,
            icon = Icons.Outlined.Download,
        )
    }
}
