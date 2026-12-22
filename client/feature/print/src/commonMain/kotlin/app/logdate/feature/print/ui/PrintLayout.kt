@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.common.AppBarTitle
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.foldable.calculateFoldableSplitLayout
import app.logdate.ui.foldable.relativeTo
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.common_back
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** How the printed thing is laid out where it is shown. */
internal enum class StageRoom {
    /** Room for one side of a card. The other is a tap away. */
    One,

    /** Both sides, one above the other. */
    Stacked,

    /** Both sides next to each other. */
    Beside,

    /** Across both halves of a screen that folds in the middle. */
    Halves,
}

/**
 * The printed thing on its own ground, and a panel of choices below or beside it.
 *
 * Never puts either across a fold. On a phone the panel is a sheet under the thing, on anything wider it
 * stands beside it.
 *
 * @param actions the buttons that stay in reach under [panel]
 * @param spansHalves whether the thing opens in the middle, like a book. On a screen that does too, it then lies
 *   across both halves with its spine on the fold.
 */
@Composable
internal fun PrintLayout(
    topBar: @Composable (Modifier) -> Unit,
    stage: @Composable (Modifier, StageRoom) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    spansHalves: Boolean = false,
) {
    val safe = WindowInsets.safeDrawing
    FoldableTabletopLayout(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer),
        topPane = {
            Column(Modifier.fillMaxSize().windowInsetsPadding(safe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                topBar(Modifier)
                stage(Modifier.weight(1f).fillMaxWidth().padding(Spacing.xl), StageRoom.Beside)
            }
        },
        bottomPane = {
            PanelSurface(RectangleShape, Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize().windowInsetsPadding(safe.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                    PanelContent(Modifier.weight(1f).fillMaxHeight(), panel)
                    Actions(Modifier.width(TabletopActionsWidth).fillMaxHeight(), actions)
                }
            }
        },
        standardContent = {
            val (origin, trackOrigin) = rememberWindowOrigin()
            val fold = rememberFoldableLayoutInfo().relativeTo(origin)
            BoxWithConstraints(Modifier.fillMaxSize().then(trackOrigin)) {
                val isShort = maxHeight < ShortHeight
                val isWide = maxWidth >= WideWidth
                val split = calculateFoldableSplitLayout(maxWidth, maxHeight, fold) as? FoldableSplitLayout.Vertical
                val isSquare = isWide && !isShort && maxWidth <= maxHeight * SQUARE_RATIO
                @StaticBranch(StaticBranchReason.LayoutStructure)
                if (split != null) {
                    Halves(topBar, stage, panel, actions, spansHalves, split.leftPane.width, split.rightPane.width)
                } else if (isSquare) {
                    Halves(topBar, stage, panel, actions, spansHalves, maxWidth / 2, maxWidth / 2)
                } else if (isWide || (isShort && maxWidth > maxHeight)) {
                    val panelWidth = if (isShort) ShortPanelWidth else minOf(maxWidth * PANEL_SHARE, PanelMaxWidth)
                    Row {
                        StageColumn(
                            topBar,
                            stage,
                            if (isShort) StageRoom.One else StageRoom.Stacked,
                            Modifier.weight(1f).fillMaxHeight(),
                        )
                        PanelSurface(
                            RoundedCornerShape(PanelCorner),
                            Modifier
                                .windowInsetsPadding(safe.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                                .padding(top = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg)
                                .width(panelWidth)
                                .fillMaxHeight(),
                        ) { PanelColumn(panel, actions) }
                    }
                } else {
                    Phone(topBar, stage, panel, actions)
                }
            }
        },
    )
}

/**
 * The thing on the left half of the screen and the panel on the right, with the hinge between them.
 *
 * While the thing [spans] both halves it lies across the top, and the panel is below it on the left. The buttons
 * stay where they are.
 */
@Composable
private fun Halves(
    topBar: @Composable (Modifier) -> Unit,
    stage: @Composable (Modifier, StageRoom) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    spans: Boolean,
    left: Dp,
    right: Dp,
) {
    val across by animateFloatAsState(if (spans) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Across the fold")
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    // The left half is the first one on every device, also where people read from right to left.
    val safeLeft = safe.calculateLeftPadding(LayoutDirection.Ltr)
    val safeRight = safe.calculateRightPadding(LayoutDirection.Ltr)
    val safeBottom = safe.calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        val barHeight = safe.calculateTopPadding() + TopBarHeight
        // Each page is as wide as its half, and the buttons that turn them are under it.
        val acrossHeight = minOf(barHeight + left + PageButtonsHeight, maxHeight * ACROSS_SHARE)
        val panelLeft = lerp(maxWidth - right, 0.dp, across)
        val panelTop = lerp(0.dp, acrossHeight, across)
        Column(
            Modifier
                .width(lerp(left, maxWidth, across))
                .height(lerp(maxHeight - safeBottom, acrossHeight, across))
                .absolutePadding(left = safeLeft, top = safe.calculateTopPadding(), right = safeRight * across),
        ) {
            topBar(Modifier)
            stage(
                Modifier.weight(1f).fillMaxWidth().padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.xl * (1 - across)),
                if (spans) StageRoom.Halves else StageRoom.Stacked,
            )
        }
        PanelSurface(
            RectangleShape,
            Modifier.absoluteOffset(x = panelLeft, y = panelTop).size(maxWidth - panelLeft, maxHeight - panelTop),
        ) {}
        var actionsHeight by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current
        PanelContent(
            Modifier
                .absoluteOffset(x = panelLeft, y = panelTop)
                .width(lerp(right, left, across))
                .height(maxHeight - panelTop - safeBottom - lerp(actionsHeight, 0.dp, across))
                .absolutePadding(
                    left = safeLeft * across,
                    top = safe.calculateTopPadding() * (1 - across),
                    right = safeRight * (1 - across),
                ),
            panel,
        )
        Actions(
            Modifier
                .align(AbsoluteAlignment.BottomRight)
                .width(right)
                .absolutePadding(right = safeRight, bottom = safeBottom)
                .onSizeChanged { actionsHeight = with(density) { it.height.toDp() } },
            actions,
        )
    }
}

/** The thing above a sheet. It makes room while someone types, so the field they type in stays in sight. */
@Composable
private fun Phone(
    topBar: @Composable (Modifier) -> Unit,
    stage: @Composable (Modifier, StageRoom) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
        val isTyping = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
        val stageHeight by animateDpAsState(
            if (isTyping) TypingStageHeight else (maxHeight - TopBarHeight) * STAGE_SHARE,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "Stage height",
        )
        Column(Modifier.fillMaxSize()) {
            topBar(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)))
            stage(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .height(stageHeight)
                    .padding(horizontal = Spacing.lg)
                    .padding(top = Spacing.xs, bottom = Spacing.sm),
                StageRoom.One,
            )
            PanelSurface(RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner), Modifier.weight(1f)) {
                PanelColumn(
                    panel,
                    actions,
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                )
            }
        }
    }
}

@Composable
private fun StageColumn(
    topBar: @Composable (Modifier) -> Unit,
    stage: @Composable (Modifier, StageRoom) -> Unit,
    room: StageRoom,
    modifier: Modifier = Modifier,
) {
    Column(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))) {
        topBar(Modifier)
        stage(Modifier.weight(1f).fillMaxWidth().padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.xl), room)
    }
}

@Composable
private fun PanelSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

@Composable
internal fun PanelColumn(
    panel: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        PanelContent(Modifier.weight(1f).fillMaxWidth(), panel)
        Actions(Modifier.fillMaxWidth(), actions)
    }
}

@Composable
private fun PanelContent(
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = PanelGutter, end = PanelGutter, top = Spacing.xl, bottom = Spacing.sm),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg),
        content = content,
    )
}

/** Content of the panel that is swapped as a whole, spaced like the panel itself. */
@Composable
internal fun PanelSection(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.lg), content = content)
}

@Composable
private fun Actions(
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.padding(start = PanelGutter, end = PanelGutter, top = Spacing.sm, bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** A bar without its own background, so the ground behind the printed thing runs to the top. */
@Composable
internal fun PrintTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = TopBarHeight).padding(start = Spacing.xs, end = Spacing.lg),
        horizontalArrangement = PresenceArrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Presence(value = onBack, axis = PresenceAxis.Horizontal) { goBack ->
            IconButton(onClick = goBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiRes.string.common_back)) }
        }
        ProvideTextStyle(MaterialTheme.typography.titleLarge) {
            AppBarTitle(title, Modifier.weight(1f).padding(start = if (onBack == null) Spacing.md else 0.dp))
        }
        trailing()
    }
}

@Composable
internal fun BarNote(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

internal val TopBarHeight = 60.dp
internal val PanelCorner = 28.dp
internal val WideWidth = 600.dp
internal val ShortHeight = 480.dp
private val PageButtonsHeight = 56.dp
private val PanelGutter = 20.dp
private val ShortPanelWidth = 360.dp
private val PanelMaxWidth = 440.dp
private val TabletopActionsWidth = 280.dp
private val TypingStageHeight = 132.dp
private const val PANEL_SHARE = 0.42f
private const val ACROSS_SHARE = 0.6f

/** The widest an open foldable is for its height. A tablet on its side is wider. */
private const val SQUARE_RATIO = 1.15f
private const val STAGE_SHARE = 0.42f
