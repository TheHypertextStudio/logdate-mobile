@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.common.AppBarTitle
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
}

/**
 * The printed thing on its own ground, and a panel of choices below or beside it.
 *
 * Never puts either across a fold. On a phone the panel is a sheet under the thing, on anything wider it
 * stands beside it.
 *
 * @param actions the buttons that stay in reach under [panel]
 */
@Composable
internal fun PrintLayout(
    topBar: @Composable (Modifier) -> Unit,
    stage: @Composable (Modifier, StageRoom) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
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
            FoldableBookLayout(
                startPane = { StageColumn(topBar, stage, StageRoom.Stacked, Modifier.fillMaxSize()) },
                endPane = {
                    PanelSurface(RectangleShape, Modifier.fillMaxSize()) {
                        PanelColumn(
                            panel,
                            actions,
                            Modifier.windowInsetsPadding(
                                safe.only(WindowInsetsSides.Vertical + WindowInsetsSides.End),
                            ),
                        )
                    }
                },
                standardContent = {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val isShort = maxHeight < ShortHeight
                        val isWide = maxWidth >= WideWidth
                        @StaticBranch(StaticBranchReason.LayoutStructure)
                        if (isWide || (isShort && maxWidth > maxHeight)) {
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
        },
    )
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
private val PanelGutter = 20.dp
private val ShortPanelWidth = 360.dp
private val PanelMaxWidth = 440.dp
private val TabletopActionsWidth = 280.dp
private val TypingStageHeight = 132.dp
private const val PANEL_SHARE = 0.42f
private const val STAGE_SHARE = 0.42f
