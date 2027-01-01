@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.PlatformBackHandler
import app.logdate.ui.foldable.rememberFoldableLayoutInfo
import app.logdate.ui.foldable.rememberWindowOrigin
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.workspace_sheet_browse
import logdate.client.ui.generated.resources.workspace_sheet_collapse
import logdate.client.ui.generated.resources.workspace_sheet_expand
import logdate.client.ui.generated.resources.workspace_sheet_full_view
import logdate.client.ui.generated.resources.workspace_sheet_show_map
import org.jetbrains.compose.resources.stringResource

/**
 * Keeps the visual focus mounted while the same supporting panel changes extent or placement.
 *
 * On phones the visual fills the screen behind the app bar, and the supporting panel is over it: a sheet on a
 * screen held upright, and a panel at one side on a screen held sideways.
 */
@Composable
// Foundation 1.11's untargeted fling is not reported by isAnimationRunning. Keep explicit takeover
// until the default covers it; WorkspaceSheetGestureTest verifies a content touch interrupts a fling.
@Suppress("DEPRECATION")
fun WorkspaceSupportingSheet(
    summary: String,
    modifier: Modifier = Modifier,
    summaryDetail: String? = null,
    focusAvailable: Boolean = true,
    initialExtent: SupportingExtent = SupportingExtent.Peek,
    supportingContextKey: String? = null,
    supportingContainment: PanelContainment = PanelContainment.Working,
    header: (@Composable () -> Unit)? = null,
    headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    focus: @Composable () -> Unit,
    supporting: @Composable (SupportingExtent) -> Unit,
) {
    var extent by rememberSaveable { mutableStateOf(if (supportingContextKey != null) SupportingExtent.Browsing else initialExtent) }
    var previousExtent by rememberSaveable { mutableStateOf(initialExtent) }
    var previousContext by rememberSaveable { mutableStateOf(supportingContextKey) }
    LaunchedEffect(supportingContextKey) {
        if (supportingContextKey != null && previousContext == null) {
            previousExtent = extent
            extent = SupportingExtent.Browsing
        } else if (supportingContextKey == null && previousContext != null) {
            extent = previousExtent
        }
        previousContext = supportingContextKey
    }
    val parentPlacement = LocalPanelLayoutInfo.current?.placement
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val foldable = rememberFoldableLayoutInfo()
    val (origin, originModifier) = rememberWindowOrigin()
    BoxWithConstraints(modifier.fillMaxSize().then(originModifier), contentAlignment = AbsoluteAlignment.TopLeft) {
        val panels =
            resolveSupportingWorkspaceComposition(
                maxWidth,
                maxHeight,
                foldable = foldable,
                origin = origin,
                layoutDirection = direction,
            )
        // A fold between the halves gives each its own panel.
        val backdrop = LocalWorkspaceBackdrop.current.takeIf { foldable.hinge?.isSeparating != true }
        val composition =
            if (backdrop != null) panels.overBackdrop(maxWidth, maxHeight) else panels.aboveNavigation(maxWidth, maxHeight)
        FillBehindAppBar(backdrop, active = focusAvailable)
        val mapBounds = composition.focus
        val anchors = supportingSheetAnchors(mapBounds.height, 160.dp * density.fontScale.coerceAtMost(2f))
        val side = composition.browse.takeIf { focusAvailable }
        val overlay = focusAvailable && side == null
        val dragAnchors = anchors.dragAnchors(with(density) { mapBounds.height.toPx() }, density.density)
        val presentationExtent =
            if (!focusAvailable) {
                SupportingExtent.Focused
            } else if (side ==
                null
            ) {
                dragAnchors.availableExtent(extent)
            } else {
                extent
            }
        val allowsFocus = !dragAnchors.positionOf(SupportingExtent.Focused).isNaN()
        val focused = presentationExtent == SupportingExtent.Focused
        val motion = rememberSupportingSheetMotion(extent, dragAnchors, onSettled = { extent = it })
        val normalSheetHeight = composition.browse?.height ?: with(density) { (-motion.state.requireOffset()).toDp() }
        val sheetHeight = if (!focusAvailable) maxHeight else normalSheetHeight
        val mapPlacement =
            if (backdrop != null) {
                PanelPlacement.Backdrop
            } else {
                mapBounds.placementAbove(
                    maxHeight,
                    otherwise =
                        if (mapBounds.x > 0.dp || parentPlacement == PanelPlacement.Floating) {
                            PanelPlacement.Floating
                        } else {
                            PanelPlacement.EdgeAttached
                        },
                )
            }
        val sides = LocalPanelSideInsets.current
        val mapSides = sides.beside(mapBounds, maxWidth, maxHeight)
        val bottomOverlap =
            if (composition.browse ==
                null
            ) {
                normalSheetHeight.coerceAtMost((mapBounds.height - 180.dp).coerceAtLeast(0.dp))
            } else {
                0.dp
            }
        val overlap =
            if (backdrop != null) {
                val sideOverlap = supportingSideOverlap(composition.browse, maxWidth)
                PaddingValues.Absolute(
                    left = mapSides.left + sideOverlap.left,
                    top = backdrop.systemTop + with(density) { backdrop.clearance.toDp() },
                    right = mapSides.right + sideOverlap.right,
                    bottom = bottomOverlap,
                )
            } else {
                PaddingValues(bottom = bottomOverlap)
            }
        Box(
            Modifier
                .absoluteOffset { IntOffset(mapBounds.x.roundToPx(), mapBounds.y.roundToPx()) }
                .size(mapBounds.width, mapBounds.height)
                .then(if (focusAvailable) Modifier else Modifier.unavailableFocus()),
        ) {
            CompositionLocalProvider(
                LocalSupportingOverlap provides overlap,
                LocalPanelSideInsets provides mapSides,
            ) {
                WorkspacePanel(
                    Modifier.fillMaxSize(),
                    placement = mapPlacement,
                ) { focus() }
            }
        }
        val sheetX = if (!focusAvailable) 0.dp else side?.x ?: mapBounds.x
        val sheetY = if (!focusAvailable) 0.dp else side?.y ?: (mapBounds.y + mapBounds.height - sheetHeight)
        val sheetWidth = if (!focusAvailable) maxWidth else side?.width ?: mapBounds.width
        val sheetBounds = PanelBounds(sheetX, sheetY, sheetWidth, sheetHeight)
        val sheetPlacement =
            if ((backdrop != null && focusAvailable) || (side == null && mapPlacement != PanelPlacement.Floating)) {
                PanelPlacement.Lower
            } else {
                sheetBounds.placementAbove(maxHeight, otherwise = PanelPlacement.Floating)
            }
        PlatformBackHandler(enabled = overlay && extent != SupportingExtent.Peek && supportingContextKey == null) {
            extent =
                SupportingExtent.Peek
        }
        CompositionLocalProvider(LocalPanelSideInsets provides sides.beside(sheetBounds, maxWidth, maxHeight)) {
            Box(Modifier.absoluteOffset { IntOffset(sheetX.roundToPx(), sheetY.roundToPx()) }.size(sheetWidth, sheetHeight)) {
                WorkspacePanel(
                    Modifier.fillMaxSize(),
                    role = PanelRole.Browse,
                    // Over a map the panel needs its own surface, whatever it holds.
                    containment = if (side == null || backdrop != null) PanelContainment.Working else supportingContainment,
                    placement = sheetPlacement,
                ) {
                    Column(
                        Modifier.fillMaxSize().then(
                            if (overlay) {
                                Modifier.nestedScroll(motion.nestedScroll).anchoredDraggable(
                                    state = motion.state,
                                    orientation = Orientation.Vertical,
                                    flingBehavior = motion.flingBehavior,
                                    startDragImmediately = motion.isSettling || motion.state.isAnimationRunning,
                                )
                            } else {
                                Modifier
                            },
                        ),
                    ) {
                        Presence(visible = side == null || header != null) {
                            FlowRow(
                                Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        if (overlay) {
                                            stateDescription = presentationExtent.name
                                            if (allowsFocus) {
                                                expand {
                                                    extent = if (anchors.canOverlay) SupportingExtent.Expanded else SupportingExtent.Focused
                                                    true
                                                }
                                            }
                                            collapse {
                                                extent = SupportingExtent.Peek
                                                true
                                            }
                                        }
                                    }.padding(start = Spacing.lg, end = Spacing.lg, top = 10.dp),
                            ) {
                                @StaticBranch(StaticBranchReason.OptionalSlot)
                                if (header != null) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) { header() }
                                        // The sheet controls belong to the overlay sheet, which appears once its map does.
                                        Presence(visible = overlay, axis = PresenceAxis.Horizontal) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val expandLabel =
                                                    when (presentationExtent) {
                                                        SupportingExtent.Peek -> stringResource(Res.string.workspace_sheet_browse)
                                                        SupportingExtent.Browsing -> stringResource(Res.string.workspace_sheet_expand)
                                                        else -> stringResource(Res.string.workspace_sheet_collapse)
                                                    }
                                                IconTooltip(label = expandLabel) {
                                                    val canStep = allowsFocus || presentationExtent != SupportingExtent.Peek
                                                    IconButton(enabled = canStep, onClick = {
                                                        extent =
                                                            when (presentationExtent) {
                                                                SupportingExtent.Peek -> {
                                                                    if (anchors.canOverlay) {
                                                                        SupportingExtent.Browsing
                                                                    } else {
                                                                        SupportingExtent.Focused
                                                                    }
                                                                }

                                                                SupportingExtent.Browsing -> {
                                                                    SupportingExtent.Expanded
                                                                }

                                                                else -> {
                                                                    SupportingExtent.Peek
                                                                }
                                                            }
                                                    }) {
                                                        Icon(
                                                            PlatformIcons.expandMore(),
                                                            expandLabel,
                                                            Modifier.then(
                                                                if ((
                                                                        presentationExtent == SupportingExtent.Peek ||
                                                                            presentationExtent == SupportingExtent.Browsing
                                                                    )
                                                                ) {
                                                                    Modifier.graphicsLayer {
                                                                        rotationZ =
                                                                            180f
                                                                    }
                                                                } else {
                                                                    Modifier
                                                                },
                                                            ),
                                                        )
                                                    }
                                                }
                                                val fullViewLabel =
                                                    if (focused) {
                                                        stringResource(Res.string.workspace_sheet_show_map)
                                                    } else {
                                                        stringResource(Res.string.workspace_sheet_full_view)
                                                    }
                                                IconTooltip(label = fullViewLabel) {
                                                    IconButton(enabled = allowsFocus, onClick = {
                                                        extent =
                                                            if (focused) {
                                                                if (anchors.canOverlay) SupportingExtent.Browsing else SupportingExtent.Peek
                                                            } else {
                                                                SupportingExtent.Focused
                                                            }
                                                    }) { Icon(PlatformIcons.openInNew(), fullViewLabel) }
                                                }
                                            }
                                        }
                                        headerActions()
                                    }
                                } else {
                                    // Without a map there is nothing to browse over, so the sheet controls leave with it.
                                    Presence(visible = focusAvailable, axis = PresenceAxis.Horizontal) {
                                        TextButton(enabled = allowsFocus || presentationExtent != SupportingExtent.Peek, onClick = {
                                            extent =
                                                if (presentationExtent ==
                                                    SupportingExtent.Peek
                                                ) {
                                                    if (anchors.canOverlay) SupportingExtent.Browsing else SupportingExtent.Focused
                                                } else {
                                                    SupportingExtent.Peek
                                                }
                                        }) {
                                            Text(
                                                if (presentationExtent == SupportingExtent.Peek) {
                                                    stringResource(Res.string.workspace_sheet_browse)
                                                } else {
                                                    stringResource(Res.string.workspace_sheet_collapse)
                                                },
                                            )
                                        }
                                    }
                                    Presence(
                                        visible = focusAvailable && presentationExtent == SupportingExtent.Browsing,
                                        axis = PresenceAxis.Horizontal,
                                    ) {
                                        TextButton(onClick = { extent = SupportingExtent.Expanded }) {
                                            Text(stringResource(Res.string.workspace_sheet_expand))
                                        }
                                    }
                                    Presence(visible = focusAvailable, axis = PresenceAxis.Horizontal) {
                                        TextButton(enabled = allowsFocus, onClick = {
                                            extent =
                                                if (focused) {
                                                    if (anchors.canOverlay) SupportingExtent.Browsing else SupportingExtent.Peek
                                                } else {
                                                    SupportingExtent.Focused
                                                }
                                        }) {
                                            Text(
                                                if (focused) {
                                                    stringResource(Res.string.workspace_sheet_show_map)
                                                } else {
                                                    stringResource(Res.string.workspace_sheet_full_view)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        // A sheet dragged down to its peek shows only its summary; the swap fades between them as it
                        // crosses the peek height instead of cutting on one frame.
                        ContentSwap(
                            targetState = overlay && extent == SupportingExtent.Peek && sheetHeight <= anchors.peek,
                            modifier = Modifier.weight(1f),
                            label = "SupportingSheetPeek",
                        ) { peeking ->
                            if (peeking) {
                                Box {
                                    @StaticBranch(StaticBranchReason.LayoutStructure)
                                    if (anchors.canOverlay) PanelHeader(summary, subtitle = summaryDetail)
                                }
                            } else {
                                Box {
                                    supporting(
                                        if (!focusAvailable) {
                                            SupportingExtent.Focused
                                        } else if (side != null) {
                                            SupportingExtent.Expanded
                                        } else if (extent ==
                                            SupportingExtent.Peek
                                        ) {
                                            SupportingExtent.Browsing
                                        } else {
                                            presentationExtent
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Suppress this mounted focus host, rather than placing an intercepting layer over the collection. */
private fun Modifier.unavailableFocus(): Modifier =
    graphicsLayer { alpha = 0f }.clearAndSetSemantics {}.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }
