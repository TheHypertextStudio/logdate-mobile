package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.FoldableBookLayout
import app.logdate.ui.adaptive.FoldableTabletopLayout
import app.logdate.ui.theme.Spacing

/** How much of what can go on the canvas shows without being asked for. */
internal enum class MaterialPlace {
    /** Opens in place of the other controls. */
    WITH_TOOLS,

    /** Always open at the side. */
    ALWAYS,
}

/** When the slides show, which depends on how much height there is. */
internal enum class StripUse {
    ALWAYS,

    /** Gone while a tool is open. */
    BETWEEN_TOOLS,

    /** Only while slides are being arranged. */
    ARRANGING_SLIDES,
}

/**
 * The pieces of the editor, placed by [EditorLayout].
 *
 * @param canvasHeight how tall the canvas has to be to show a slide across a width
 * @param topBar back, undo, size and sharing, across the window; false leaves out the way back
 * @param backButton only the way back, where there is no top bar
 * @param sideBar the rest of the top bar as a toolbar at the side
 * @param strip small pictures of the slides
 * @param toolbar the tools, or what can be done with the selected item; true stands it upright
 * @param toolbarOrPanel the open tool's controls in place of the toolbar, where they don't fit beside the canvas
 * @param panel the open tool's controls, beside the canvas
 */
internal class EditorParts(
    val viewport: CanvasViewportState,
    val canvasHeight: (Dp) -> Dp,
    val canvas: @Composable () -> Unit,
    val topBar: @Composable (hasBack: Boolean) -> Unit,
    val backButton: @Composable () -> Unit,
    val sideBar: @Composable () -> Unit,
    val strip: @Composable (StripUse) -> Unit,
    val toolbar: @Composable (Modifier, Boolean, MaterialPlace) -> Unit,
    val toolbarOrPanel: @Composable (Modifier) -> Unit,
    val panel: @Composable (Modifier, MaterialPlace) -> Unit,
)

/**
 * Arranges the editor for the window and any fold through it.
 *
 * The canvas fills the window and everything else floats over it. In a window wider than tall the height is
 * what slides need, so the tools stand along the start edge and open beside the canvas. In a tall one they lie
 * under it. A folded device keeps the canvas in one half and the controls in the other.
 */
@Composable
internal fun EditorLayout(
    parts: EditorParts,
    modifier: Modifier = Modifier,
) {
    val insets = WindowInsets.safeDrawing.union(WindowInsets.ime)
    FoldableTabletopLayout(
        modifier = modifier.fillMaxSize(),
        topPane = {
            parts.Floating(FloatingControls(start = { WayBack(parts) }), insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
        },
        bottomPane = { pane ->
            parts.HalfOfControls(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom), pane.width)
        },
        standardContent = {
            FoldableBookLayout(
                startPane = {
                    parts.Floating(
                        FloatingControls(
                            top = { parts.topBar(true) },
                            strip = { parts.strip(StripUse.ALWAYS) },
                            bottom = { parts.toolbar(Modifier, false, MaterialPlace.ALWAYS) },
                        ),
                        insets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
                    )
                },
                endPane = {
                    parts.panel(
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(
                                insets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical),
                            ).padding(Spacing.lg),
                        MaterialPlace.ALWAYS,
                    )
                },
                standardContent = { BoxWithConstraints(Modifier.fillMaxSize()) { WholeWindow(parts, insets) } },
            )
        },
    )
}

/** The editor in a window without a fold. */
@Composable
private fun BoxWithConstraintsScope.WholeWindow(
    parts: EditorParts,
    insets: WindowInsets,
) {
    val isWiderThanTall = maxWidth > maxHeight
    val isShort = isWiderThanTall && maxHeight < TallHeight
    val material = if (maxWidth >= WideWidth && !isShort) MaterialPlace.ALWAYS else MaterialPlace.WITH_TOOLS
    val isBeside = isWiderThanTall || material == MaterialPlace.ALWAYS
    val panelWidth = if (maxWidth >= RoomyWidth) 360.dp else minOf(320.dp, maxWidth * PANEL_SHARE)

    val controls =
        when {
            isShort -> parts.aroundShortCanvas(panelWidth)
            isWiderThanTall -> parts.besideCanvas(panelWidth, material)
            isBeside -> parts.besideTallCanvas(panelWidth)
            else -> parts.underCanvas()
        }
    parts.Floating(controls, insets)
}

/** No height for a bar or the slides: everything stands at the two sides. */
private fun EditorParts.aroundShortCanvas(panelWidth: Dp) =
    FloatingControls(
        start = {
            Column(Modifier.fillMaxHeight().padding(vertical = Spacing.sm)) {
                backButton()
                toolbar(Modifier.weight(1f), true, MaterialPlace.WITH_TOOLS)
            }
        },
        end = {
            Row(Modifier.fillMaxHeight().padding(vertical = Spacing.sm)) {
                sideBar()
                panel(Modifier.width(panelWidth).fillMaxHeight(), MaterialPlace.WITH_TOOLS)
            }
        },
        strip = { strip(StripUse.ARRANGING_SLIDES) },
    )

/** Tools along the start edge, which open at the end. */
private fun EditorParts.besideCanvas(
    panelWidth: Dp,
    material: MaterialPlace,
) = FloatingControls(
    top = { topBar(true) },
    start = {
        Column(Modifier.fillMaxHeight().padding(vertical = Spacing.sm)) { toolbar(Modifier.weight(1f), true, material) }
    },
    end = { SidePanel(panelWidth, material) },
    strip = { strip(StripUse.ALWAYS) },
)

/** Tools under the canvas, which open at the end. */
private fun EditorParts.besideTallCanvas(panelWidth: Dp) =
    FloatingControls(
        top = { topBar(true) },
        end = { SidePanel(panelWidth, MaterialPlace.ALWAYS) },
        strip = { strip(StripUse.ALWAYS) },
        bottom = { toolbar(Modifier, false, MaterialPlace.ALWAYS) },
    )

/** Tools under the canvas, which open in their own place. */
private fun EditorParts.underCanvas(hasBack: Boolean = true) =
    FloatingControls(
        top = { topBar(hasBack) },
        strip = { strip(StripUse.BETWEEN_TOOLS) },
        bottom = { toolbarOrPanel(Modifier) },
    )

@Composable
private fun EditorParts.SidePanel(
    width: Dp,
    material: MaterialPlace,
) = panel(Modifier.width(width).fillMaxHeight().padding(vertical = Spacing.sm), material)

/** The way back in the window's corner, over the slides in the upper half of a device folded like a laptop. */
@Composable
private fun WayBack(parts: EditorParts) = Box(Modifier.padding(vertical = Spacing.sm)) { parts.backButton() }

/** The controls in the lower half of a device folded like a laptop. */
@Composable
private fun EditorParts.HalfOfControls(
    insets: WindowInsets,
    width: Dp,
) {
    FloatingLayout(
        canvasHeight = null,
        canvas = {},
        controls =
            if (width >= RoomForTwo) {
                FloatingControls(
                    top = { topBar(false) },
                    end = { SidePanel(width / 2, MaterialPlace.ALWAYS) },
                    strip = { strip(StripUse.ALWAYS) },
                    bottom = { toolbar(Modifier, false, MaterialPlace.ALWAYS) },
                )
            } else {
                underCanvas(hasBack = false)
            },
        onPadding = {},
        modifier = Modifier.fillMaxSize(),
        insets = insets,
    )
}

@Composable
private fun EditorParts.Floating(
    controls: FloatingControls,
    insets: WindowInsets,
) = FloatingLayout(
    canvasHeight = canvasHeight,
    canvas = canvas,
    controls = controls,
    onPadding = { viewport.padding = it },
    modifier = Modifier.fillMaxSize(),
    insets = insets,
)

private val RoomForTwo = 720.dp

/** A window this wide has room for a panel beside the canvas even when it is taller than wide. */
internal val WideWidth = 840.dp
private val RoomyWidth = 1200.dp

/** A window lower than this has no height for a bar across it. */
internal val TallHeight = 480.dp

/** The most of a window's width an open tool takes. */
private const val PANEL_SHARE = 0.38f
