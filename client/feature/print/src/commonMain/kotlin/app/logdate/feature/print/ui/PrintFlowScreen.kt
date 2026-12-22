@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import app.logdate.feature.print.order.PaymentMethod
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.theme.PrintTheme
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.rememberLogDateHaptics
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_cancel_order
import logdate.client.feature.print.generated.resources.print_cancel_until
import logdate.client.feature.print.generated.resources.print_cancelled
import logdate.client.feature.print.generated.resources.print_next
import logdate.client.feature.print.generated.resources.print_not_charged
import logdate.client.feature.print.generated.resources.print_order_placed
import logdate.client.feature.print.generated.resources.print_pay
import logdate.client.feature.print.generated.resources.print_paying
import logdate.client.feature.print.generated.resources.print_save_file
import logdate.client.feature.print.generated.resources.print_saved
import logdate.client.feature.print.generated.resources.print_step_address
import logdate.client.feature.print.generated.resources.print_step_of
import logdate.client.feature.print.generated.resources.print_step_review
import logdate.client.feature.print.generated.resources.print_too_late
import logdate.client.ui.generated.resources.common_done
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Everything someone can do from the address on, the same for anything printed. */
internal class PrintFlowActions(
    val onBack: () -> Unit,
    val onClose: () -> Unit,
    val onNext: () -> Unit,
    val addresses: AddressActions,
    val onAnswerUnit: (String?) -> Unit,
    val onChangeAddress: () -> Unit,
    val onChangePayment: () -> Unit,
    val onChoosePayment: (PaymentMethod) -> Unit,
    val onPay: () -> Unit,
    val onSaveFile: (() -> Unit)?,
    val onCancelOrder: () -> Unit,
)

/**
 * The actions of [viewModel], remembered.
 *
 * @param fileName what a saved print file is called at first
 * @param makeFile draws the print file, or returns null when a picture can't be read
 */
@Composable
internal fun <D : Any> rememberPrintFlowActions(
    viewModel: PrintFlowViewModel<D>,
    fileName: String,
    makeFile: suspend (D) -> ByteArray?,
    onClose: () -> Unit,
): PrintFlowActions {
    val saveFile = rememberFileSaver { write -> viewModel.save(makeFile, write) }
    val pickContact = rememberAddressPicker(viewModel::useContact)
    return remember(viewModel, makeFile, saveFile, pickContact, fileName, onClose) {
        viewModel.flowActions(
            onClose = onClose,
            onContacts = pickContact,
            onPay = { viewModel.pay(makeFile) },
            onSaveFile = saveFile?.let { save -> { save(fileName) } },
        )
    }
}

internal fun <D : Any> PrintFlowViewModel<D>.flowActions(
    onClose: () -> Unit,
    onContacts: (() -> Unit)?,
    onPay: () -> Unit,
    onSaveFile: (() -> Unit)?,
) = PrintFlowActions(
    onBack = { if (!back()) onClose() },
    onClose = onClose,
    onNext = ::next,
    addresses =
        AddressActions(
            onToggle = ::togglePerson,
            onNew = ::addPerson,
            onContacts = onContacts,
            onEditForm = ::editForm,
            onAdd = { addFromForm() },
            onCloseForm = ::closeForm,
        ),
    onAnswerUnit = ::answerUnit,
    onChangeAddress = ::changeAddress,
    onChangePayment = ::changePayment,
    onChoosePayment = ::choosePayment,
    onPay = onPay,
    onSaveFile = onSaveFile,
    onCancelOrder = ::cancelOrder,
)

/**
 * The screens that take something from being made to being ordered, in the colors of the thing itself.
 *
 * @param sample a small picture that those colors can be read from
 * @param makingTitle names the steps where the thing is made
 * @param stage shows the thing. Its last parameter says whether it was just ordered.
 * @param making the choices for one of those first steps
 * @param preview the thing by itself, over everything else. Takes what closes it.
 * @param opensOn the step where the thing lies open like a book
 */
@Composable
internal fun <D> PrintFlowContent(
    state: PrintFlowState<D>,
    actions: PrintFlowActions,
    sample: Painter?,
    makingTitle: @Composable (PrintStep) -> String,
    stage: @Composable (Modifier, StageRoom, Boolean) -> Unit,
    making: @Composable ColumnScope.(PrintFlowState<D>) -> Unit,
    preview: @Composable (() -> Unit) -> Unit,
    opensOn: PrintStep? = null,
) {
    val isPlaced = state.step == PrintStep.Placed
    val isCancelled = isPlaced && state.orders.isNotEmpty() && state.orders.all { it.status == PrintStatus.Cancelled }
    var isPreviewing by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberLogDateHaptics()
    val onBack = if (isPlaced) actions.onClose else actions.onBack
    LaunchedEffect(isPlaced) { if (isPlaced) haptics.saveSucceeded() }
    PlatformBackHandler(enabled = true, onBack = onBack)

    PrintTheme(sample) {
        Box(Modifier.fillMaxSize()) {
            PrintLayout(
                topBar = { FlowTopBar(state, makingTitle, onBack, it) },
                stage = { modifier, room -> stage(modifier, room, isPlaced && !isCancelled) },
                panel = { StepPanel(state, actions, making) },
                actions = { StepActions(state, isCancelled, actions, onPreview = { isPreviewing = true }) },
                spansHalves = state.step == opensOn,
            )
            Presence(visible = isPreviewing, axis = PresenceAxis.Fade) { preview { isPreviewing = false } }
        }
    }
}

@Composable
private fun FlowTopBar(
    state: PrintFlowState<*>,
    makingTitle: @Composable (PrintStep) -> String,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val title =
        when (state.step) {
            PrintStep.Address -> stringResource(Res.string.print_step_address)
            PrintStep.Review -> stringResource(Res.string.print_step_review)
            PrintStep.Placed -> state.item.title(state.recipients)
            else -> makingTitle(state.step)
        }
    PrintTopBar(title, onBack, modifier) {
        Presence(visible = state.step != PrintStep.Placed, axis = PresenceAxis.Fade) {
            val number = state.steps.indexOf(state.step).takeIf { it >= 0 } ?: state.steps.lastIndex
            BarNote(stringResource(Res.string.print_step_of, number + 1, state.steps.size))
        }
    }
}

@Composable
private fun <D> StepPanel(
    state: PrintFlowState<D>,
    actions: PrintFlowActions,
    making: @Composable ColumnScope.(PrintFlowState<D>) -> Unit,
) {
    // Leaving a step keeps showing what it had, so only the step decides when the panel changes.
    ContentSwap(state, contentKey = { it.step }) { shown ->
        when (shown.step) {
            PrintStep.Address -> {
                PanelSection { AddressPanel(shown, actions.addresses) }
            }

            PrintStep.Review -> {
                PanelSection {
                    ReviewPanel(
                        state = shown,
                        onAnswerUnit = actions.onAnswerUnit,
                        onChangeAddress = actions.onChangeAddress,
                        onChangePayment = actions.onChangePayment,
                        onChoosePayment = actions.onChoosePayment,
                    )
                }
            }

            PrintStep.Placed -> {
                PanelSection { PlacedPanel(shown) }
            }

            else -> {
                PanelSection { making(shown) }
            }
        }
    }
}

@Composable
private fun PlacedPanel(state: PrintFlowState<*>) {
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
    Presence(visible = state.notice == PrintNotice.TooLateToCancel) {
        NoticeCard(Icons.Outlined.ErrorOutline, stringResource(Res.string.print_too_late), detail = null)
    }
    Presence(value = order.track().takeIf { it.isNotEmpty() }) { OrderTrack(it) }
}

@Composable
private fun StepActions(
    state: PrintFlowState<*>,
    isCancelled: Boolean,
    actions: PrintFlowActions,
    onPreview: () -> Unit,
) {
    val canCancel = state.step == PrintStep.Placed && !isCancelled && state.orders.any { it.status == PrintStatus.Open }
    Presence(visible = canCancel) { QuietAction(stringResource(Res.string.print_cancel_order), actions.onCancelOrder) }
    val isPaying = state.work == PrintWork.Paying
    MainAction(
        label =
            when {
                state.step == PrintStep.Placed -> stringResource(UiRes.string.common_done)
                isPaying -> stringResource(Res.string.print_paying)
                state.step == PrintStep.Review -> stringResource(Res.string.print_pay, state.quote.total.amount)
                else -> stringResource(Res.string.print_next)
            },
        onClick =
            when (state.step) {
                PrintStep.Placed -> actions.onClose
                PrintStep.Review -> actions.onPay
                else -> actions.onNext
            },
        enabled = if (state.step == PrintStep.Review) state.canPay else state.canGoOn,
        isBusy = isPaying,
        onPreview = onPreview.takeIf { state.isReady },
    )
    Presence(visible = state.step == PrintStep.Review && actions.onSaveFile != null) {
        QuietAction(
            stringResource(if (state.notice == PrintNotice.Saved) Res.string.print_saved else Res.string.print_save_file),
            onClick = { actions.onSaveFile?.invoke() },
            enabled = state.work == null,
            icon = Icons.Outlined.Download,
        )
    }
}
