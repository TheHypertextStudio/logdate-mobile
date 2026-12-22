@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintStatus
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.clockTime
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import app.logdate.util.toReadableDateShort
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_arrived_by
import logdate.client.feature.print.generated.resources.print_arrives_dates
import logdate.client.feature.print.generated.resources.print_book
import logdate.client.feature.print.generated.resources.print_can_cancel_until
import logdate.client.feature.print.generated.resources.print_cancelled_row
import logdate.client.feature.print.generated.resources.print_needs_attention
import logdate.client.feature.print.generated.resources.print_no_orders
import logdate.client.feature.print.generated.resources.print_no_orders_detail
import logdate.client.feature.print.generated.resources.print_orders
import logdate.client.feature.print.generated.resources.print_printing_now
import logdate.client.feature.print.generated.resources.print_refunded
import logdate.client.feature.print.generated.resources.print_returned_row
import logdate.client.feature.print.generated.resources.print_step_sheet
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Everything that was ordered, where it is now, and what can still be done about it.
 *
 * @param onNewSheet starts a sticker sheet, or null where stickers can't be made
 */
@Composable
internal fun OrdersScreen(
    onClose: () -> Unit,
    onOrderAgain: (PrintOrder) -> Unit,
    onNewBook: (() -> Unit)? = null,
    onNewSheet: (() -> Unit)? = null,
    viewModel: OrdersViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    OrdersContent(
        state,
        remember(
            viewModel,
            onClose,
            onOrderAgain,
            onNewBook,
            onNewSheet,
        ) { viewModel.actions(onClose, onOrderAgain, onNewBook, onNewSheet) },
    )
}

internal fun OrdersViewModel.actions(
    onClose: () -> Unit,
    onOrderAgain: (PrintOrder) -> Unit,
    onNewBook: (() -> Unit)? = null,
    onNewSheet: (() -> Unit)? = null,
) = OrderActions(
    onBack = { if (!back()) onClose() },
    onOpen = ::open,
    onCancel = ::cancel,
    onEditAddress = ::showAddress,
    onEditForm = ::editForm,
    onSaveAddress = ::saveAddress,
    onMailAgain = ::mailAgain,
    onReport = ::showProblem,
    onChooseProblem = ::chooseProblem,
    onNext = ::showFix,
    onChooseFix = ::chooseFix,
    onApplyFix = ::applyFix,
    onReceipt = ::showReceipt,
    onOrderAgain = onOrderAgain,
    onNewBook = onNewBook,
    onNewSheet = onNewSheet,
)

@Composable
internal fun OrdersContent(
    state: OrdersState,
    actions: OrderActions,
) {
    PlatformBackHandler(enabled = true, onBack = actions.onBack)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        FoldableTabletopLayout(
            topPane = {
                WithOrder(state) { order ->
                    OnOrder(order) { stage ->
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                        ) {
                            PrintTopBar(order.item.title(listOf(order.recipient)), actions.onBack)
                            stage(Modifier.weight(1f).fillMaxWidth().padding(Spacing.xl), StageRoom.Beside)
                        }
                    }
                }
            },
            bottomPane = {
                Row(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                ) {
                    OrderList(state, actions, MaterialTheme.colorScheme.surfaceContainer, Modifier.weight(1f))
                    WithOrder(state, Modifier.weight(1f)) { order ->
                        OnOrder(order) { PanelColumn({ OrderPanel(state, order, actions) }, { OrderButtons(state, order, actions) }) }
                    }
                }
            },
            standardContent = {
                FoldableBookLayout(
                    startPane = { ListPane(state, actions, Modifier.fillMaxSize()) },
                    endPane = { DetailPane(state, actions, RectangleShape, Modifier.fillMaxSize()) },
                    standardContent = {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val listWidth = minOf(maxWidth * LIST_SHARE, ListMaxWidth)
                            @StaticBranch(StaticBranchReason.LayoutStructure)
                            if (maxWidth >= WideWidth) {
                                Row {
                                    ListPane(state, actions, Modifier.width(listWidth).fillMaxHeight())
                                    DetailPane(
                                        state,
                                        actions,
                                        RoundedCornerShape(PanelCorner),
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .windowInsetsPadding(
                                                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End),
                                            ).padding(top = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
                                    )
                                }
                            } else {
                                PhoneOrders(state, actions)
                            }
                        }
                    },
                )
            },
        )
    }
}

/** The list, and an opened order in its place. */
@Composable
private fun PhoneOrders(
    state: OrdersState,
    actions: OrderActions,
) {
    ContentSwap(state.open, Modifier.fillMaxSize(), contentKey = { it?.id }) { order ->
        if (order == null) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
            ) {
                PrintTopBar(stringResource(Res.string.print_orders), actions.onBack)
                Surface(
                    Modifier.weight(1f).fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner),
                    color = MaterialTheme.colorScheme.surface,
                ) { OrderList(state, actions, MaterialTheme.colorScheme.surfaceContainer, isOpenMarked = false) }
            }
        } else {
            OnOrder(order) { stage ->
                PrintLayout(
                    topBar = { PrintTopBar(order.item.title(listOf(order.recipient)), actions.onBack, it) },
                    stage = stage,
                    panel = { OrderPanel(state, order, actions) },
                    actions = { OrderButtons(state, order, actions) },
                )
            }
        }
    }
}

@Composable
private fun ListPane(
    state: OrdersState,
    actions: OrderActions,
    modifier: Modifier,
) {
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))) {
        PrintTopBar(stringResource(Res.string.print_orders), actions.onBack)
        OrderList(state, actions, MaterialTheme.colorScheme.surface, Modifier.weight(1f))
    }
}

/** An order beside the list: its card above what is known about it, or next to that where there is room. */
@Composable
private fun DetailPane(
    state: OrdersState,
    actions: OrderActions,
    shape: Shape,
    modifier: Modifier,
) {
    WithOrder(state, modifier) { order ->
        OnOrder(order) { stage ->
            Surface(Modifier.fillMaxSize(), shape = shape, color = MaterialTheme.colorScheme.surface) {
                BoxWithConstraints {
                    val panel = @Composable { PanelColumn({ OrderPanel(state, order, actions) }, { OrderButtons(state, order, actions) }) }
                    val pictureHeight = maxHeight * PICTURE_SHARE
                    val ground = Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    @StaticBranch(StaticBranchReason.LayoutStructure)
                    when {
                        maxWidth >= SideBySideWidth -> {
                            Row {
                                stage(ground.weight(1f).fillMaxHeight().padding(Spacing.xl), StageRoom.Stacked)
                                Box(Modifier.width(InfoWidth)) { panel() }
                            }
                        }

                        maxHeight >= ShortHeight -> {
                            Column {
                                stage(
                                    ground
                                        .fillMaxWidth()
                                        .height(pictureHeight)
                                        .padding(horizontal = Spacing.xl)
                                        .padding(top = Spacing.xl, bottom = Spacing.sm),
                                    StageRoom.One,
                                )
                                Box(Modifier.weight(1f)) { panel() }
                            }
                        }

                        else -> {
                            panel()
                        }
                    }
                }
            }
        }
    }
}

/** Shows the opened order, or the newest, and nothing while there are none. */
@Composable
private fun WithOrder(
    state: OrdersState,
    modifier: Modifier = Modifier,
    content: @Composable (PrintOrder) -> Unit,
) {
    ContentSwap(state.openOrNewest, modifier.fillMaxSize(), contentKey = { it?.id }) { order ->
        if (order != null) content(order)
    }
}

@Composable
private fun OrderList(
    state: OrdersState,
    actions: OrderActions,
    rowColor: Color,
    modifier: Modifier = Modifier,
    isOpenMarked: Boolean = true,
) {
    Column(modifier.fillMaxSize()) {
        Presence(visible = actions.onNewBook != null || actions.onNewSheet != null) {
            FlowRow(
                Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg),
                horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            ) {
                Presence(value = actions.onNewSheet, axis = PresenceAxis.Horizontal) {
                    TonalAction(stringResource(Res.string.print_step_sheet), it, icon = Icons.Outlined.Add)
                }
                Presence(value = actions.onNewBook, axis = PresenceAxis.Horizontal) {
                    TonalAction(stringResource(Res.string.print_book), it, icon = Icons.Outlined.Add)
                }
            }
        }
        Rows(state, actions.onOpen, rowColor, isOpenMarked, Modifier.weight(1f))
    }
}

@Composable
private fun Rows(
    state: OrdersState,
    onOpen: (PrintOrder) -> Unit,
    rowColor: Color,
    isOpenMarked: Boolean,
    modifier: Modifier,
) {
    ContentSwap(state.orders, modifier.fillMaxWidth(), contentKey = { it?.isEmpty() }) { orders ->
        when {
            orders == null -> { }

            orders.isEmpty() -> {
                Headline(
                    stringResource(Res.string.print_no_orders),
                    stringResource(Res.string.print_no_orders_detail),
                    Modifier.padding(Spacing.xl),
                )
            }

            else -> {
                val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                LazyColumn(
                    Modifier.fillMaxSize().windowInsetsPadding(bottom),
                    contentPadding = PaddingValues(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(orders, key = { _, order -> order.id.toString() }) { index, order ->
                        OrderRow(
                            order,
                            isOpen = isOpenMarked && order.id == state.openOrNewest?.id,
                            shape = joinedRowShape(index, orders.size, isOpenMarked && order.id == state.openOrNewest?.id),
                            color = rowColor,
                            onClick = { onOpen(order) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderRow(
    order: PrintOrder,
    isOpen: Boolean,
    shape: Shape,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = if (isOpen) colors.secondaryContainer else color,
        contentColor = if (isOpen) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier
                .clickableButton(onClick = onClick)
                .semantics { selected = isOpen }
                .heightIn(min = 92.dp)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The row already says who the card is for.
            Box(Modifier.size(ThumbWidth, ThumbHeight).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                OrderThumb(order.item)
            }
            Column(Modifier.weight(1f)) {
                Text(order.item.title(listOf(order.recipient)), style = MaterialTheme.typography.titleMedium)
                Text(order.summary(), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Presence(visible = order.status == PrintStatus.Returned, axis = PresenceAxis.Fade) {
                Box(
                    Modifier.size(32.dp).background(colors.tertiary, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PriorityHigh,
                        stringResource(Res.string.print_needs_attention),
                        Modifier.size(18.dp),
                        tint = colors.onTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrintOrder.summary(): String =
    when (status) {
        PrintStatus.Open -> {
            stringResource(Res.string.print_can_cancel_until, run.printsAt.clockTime())
        }

        PrintStatus.Printing -> {
            stringResource(Res.string.print_printing_now)
        }

        PrintStatus.Mailed -> {
            stringResource(Res.string.print_arrives_dates, run.arrivesFrom.toReadableDateShort(), run.arrivesTo.toReadableDateShort())
        }

        PrintStatus.Arrived -> {
            stringResource(Res.string.print_arrived_by, run.arrivesTo.toReadableDateShort())
        }

        PrintStatus.Returned -> {
            stringResource(Res.string.print_returned_row)
        }

        PrintStatus.Cancelled -> {
            stringResource(Res.string.print_cancelled_row)
        }

        PrintStatus.Refunded -> {
            stringResource(Res.string.print_refunded)
        }
    }

private val ThumbWidth = 76.dp
private val ThumbHeight = 64.dp
private val ListMaxWidth = 440.dp
private val InfoWidth = 380.dp
private val SideBySideWidth = 720.dp
private const val LIST_SHARE = 0.42f
private const val PICTURE_SHARE = 0.34f
