@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import app.logdate.feature.print.card.PostcardPainter
import app.logdate.feature.print.card.THUMB_PX
import app.logdate.feature.print.card.rememberCardPhoto
import app.logdate.feature.print.card.rememberPhotoSample
import app.logdate.feature.print.card.rememberPostcardPainter
import app.logdate.feature.print.order.PrintOrder
import app.logdate.feature.print.order.PrintStatus
import app.logdate.feature.print.theme.PrintTheme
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
import logdate.client.feature.print.generated.resources.print_can_cancel_until
import logdate.client.feature.print.generated.resources.print_cancelled_row
import logdate.client.feature.print.generated.resources.print_needs_attention
import logdate.client.feature.print.generated.resources.print_no_orders
import logdate.client.feature.print.generated.resources.print_no_orders_detail
import logdate.client.feature.print.generated.resources.print_orders
import logdate.client.feature.print.generated.resources.print_postcard_to
import logdate.client.feature.print.generated.resources.print_printing_now
import logdate.client.feature.print.generated.resources.print_refunded
import logdate.client.feature.print.generated.resources.print_returned_row
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Everything that was ordered, where it is now, and what can still be done about it. */
@Composable
internal fun OrdersScreen(
    onClose: () -> Unit,
    onOrderAgain: (PrintOrder) -> Unit,
    viewModel: OrdersViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    OrdersContent(
        state,
        remember(viewModel, onClose, onOrderAgain) { viewModel.actions(onClose, onOrderAgain) },
    )
}

internal fun OrdersViewModel.actions(
    onClose: () -> Unit,
    onOrderAgain: (PrintOrder) -> Unit,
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
)

@Composable
internal fun OrdersContent(
    state: OrdersState,
    actions: OrderActions,
) {
    PlatformBackHandler(enabled = true, onBack = actions.onBack)
    val painter = rememberPostcardPainter(MaterialTheme.typography.bodyLarge)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        FoldableTabletopLayout(
            topPane = {
                WithOrder(state) { order ->
                    OnOrder(order, painter) { card ->
                        Column(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
                        ) {
                            PrintTopBar(order.title(), actions.onBack)
                            PostcardStage(card, StageRoom.Beside, Modifier.weight(1f).fillMaxWidth().padding(Spacing.xl))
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
                    OrderList(state, painter, actions.onOpen, MaterialTheme.colorScheme.surfaceContainer, Modifier.weight(1f))
                    WithOrder(state, Modifier.weight(1f)) { order ->
                        OnOrder(
                            order,
                            painter,
                        ) { PanelColumn({ OrderPanel(state, order, actions) }, { OrderButtons(state, order, actions) }) }
                    }
                }
            },
            standardContent = {
                FoldableBookLayout(
                    startPane = { ListPane(state, painter, actions, Modifier.fillMaxSize()) },
                    endPane = { DetailPane(state, painter, actions, RectangleShape, Modifier.fillMaxSize()) },
                    standardContent = {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val listWidth = minOf(maxWidth * LIST_SHARE, ListMaxWidth)
                            @StaticBranch(StaticBranchReason.LayoutStructure)
                            if (maxWidth >= WideWidth) {
                                Row {
                                    ListPane(state, painter, actions, Modifier.width(listWidth).fillMaxHeight())
                                    DetailPane(
                                        state,
                                        painter,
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
                                PhoneOrders(state, painter, actions)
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
    painter: PostcardPainter,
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
                ) { OrderList(state, painter, actions.onOpen, MaterialTheme.colorScheme.surfaceContainer, isOpenMarked = false) }
            }
        } else {
            OnOrder(order, painter) { card ->
                PrintLayout(
                    topBar = { PrintTopBar(order.title(), actions.onBack, it) },
                    stage = { modifier, room -> PostcardStage(card, room, modifier) },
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
    painter: PostcardPainter,
    actions: OrderActions,
    modifier: Modifier,
) {
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))) {
        PrintTopBar(stringResource(Res.string.print_orders), actions.onBack)
        OrderList(state, painter, actions.onOpen, MaterialTheme.colorScheme.surface, Modifier.weight(1f))
    }
}

/** An order beside the list: its card above what is known about it, or next to that where there is room. */
@Composable
private fun DetailPane(
    state: OrdersState,
    painter: PostcardPainter,
    actions: OrderActions,
    shape: Shape,
    modifier: Modifier,
) {
    WithOrder(state, modifier) { order ->
        OnOrder(order, painter) { card ->
            Surface(Modifier.fillMaxSize(), shape = shape, color = MaterialTheme.colorScheme.surface) {
                BoxWithConstraints {
                    val panel = @Composable { PanelColumn({ OrderPanel(state, order, actions) }, { OrderButtons(state, order, actions) }) }
                    val pictureHeight = maxHeight * PICTURE_SHARE
                    val ground = Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                    @StaticBranch(StaticBranchReason.LayoutStructure)
                    when {
                        maxWidth >= SideBySideWidth -> {
                            Row {
                                PostcardStage(card, StageRoom.Stacked, ground.weight(1f).fillMaxHeight().padding(Spacing.xl))
                                Box(Modifier.width(InfoWidth)) { panel() }
                            }
                        }

                        maxHeight >= ShortHeight -> {
                            Column {
                                PostcardStage(
                                    card,
                                    StageRoom.One,
                                    ground
                                        .fillMaxWidth()
                                        .height(
                                            pictureHeight,
                                        ).padding(horizontal = Spacing.xl)
                                        .padding(top = Spacing.xl, bottom = Spacing.sm),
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

/** The colors of an order's card, and the card itself. */
@Composable
private fun OnOrder(
    order: PrintOrder,
    painter: PostcardPainter,
    content: @Composable (CardOnStage) -> Unit,
) {
    val photo = rememberCardPhoto(order.card.photoUri)
    PrintTheme(rememberPhotoSample(order.card.photoUri)) {
        content(CardOnStage(order.card, photo, painter, listOf(order.recipient.name) + order.recipient.lines()))
    }
}

@Composable
private fun OrderList(
    state: OrdersState,
    painter: PostcardPainter,
    onOpen: (PrintOrder) -> Unit,
    rowColor: Color,
    modifier: Modifier = Modifier,
    isOpenMarked: Boolean = true,
) {
    ContentSwap(state.orders, modifier.fillMaxSize(), contentKey = { it?.isEmpty() }) { orders ->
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
                            painter,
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
    painter: PostcardPainter,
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
            val photo = rememberCardPhoto(order.card.photoUri, THUMB_PX)
            // The row already says who the card is for.
            Box(Modifier.size(ThumbWidth, ThumbHeight).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                CardFront(order.card, photo, painter, Modifier.floating())
            }
            Column(Modifier.weight(1f)) {
                Text(order.title(), style = MaterialTheme.typography.titleMedium)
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
private fun PrintOrder.title(): String = stringResource(Res.string.print_postcard_to, recipient.shortName)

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
