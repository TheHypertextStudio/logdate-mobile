package app.logdate.ui.workspace

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.relativeTo

enum class PanelRole { Browse, Focus, Inspector }

/** Where a panel sits. A [Backdrop] fills a phone's screen behind the app bar and everything else on it. */
enum class PanelPlacement { Floating, EdgeAttached, Upper, Lower, Backdrop }

data class PanelConstraints(
    val minimumWidth: Dp,
    val preferredWidth: Dp,
    val maximumWidth: Dp? = null,
) {
    companion object {
        val Browse = PanelConstraints(280.dp, 320.dp, 360.dp)
        val Reading = PanelConstraints(320.dp, 720.dp)
        val ReadingCollection = PanelConstraints(320.dp, 560.dp, 560.dp)
        val Visual = PanelConstraints(360.dp, 720.dp)
        val Inspector = PanelConstraints(280.dp, 320.dp, 360.dp)
    }
}

data class PanelLayoutInfo(
    val role: PanelRole,
    val placement: PanelPlacement,
    val width: Dp,
    val height: Dp,
)

data class PanelBounds(
    val x: Dp,
    val y: Dp,
    val width: Dp,
    val height: Dp,
)

data class WorkspaceComposition(
    val focus: PanelBounds,
    val browse: PanelBounds? = null,
    val inspector: PanelBounds? = null,
) {
    /** This composition with the focus filling the whole space and the panel beside it over it, down to the bottom. */
    internal fun overBackdrop(
        width: Dp,
        height: Dp,
    ): WorkspaceComposition =
        WorkspaceComposition(
            focus = PanelBounds(0.dp, 0.dp, width, height),
            browse = browse?.run { copy(height = height - y) },
        )

    /**
     * This composition above a navigation bar. A panel that stops one gutter short of the bar or of either
     * side runs on to it, so its corners never cut into what it shows.
     */
    internal fun toEdgesAboveBar(
        width: Dp,
        height: Dp,
    ): WorkspaceComposition {
        fun PanelBounds.extended(): PanelBounds {
            val left = if (x <= PANEL_GUTTER) 0.dp else x
            val end = x + this.width
            val right = if (end >= width - PANEL_GUTTER - ROUNDING) width else end
            val bottom = y + this.height
            return PanelBounds(left, y, right - left, if (bottom >= height - PANEL_GUTTER - ROUNDING) height - y else this.height)
        }
        return WorkspaceComposition(focus.extended(), browse?.extended(), inspector?.extended())
    }
}

/** The space between panels, and between a panel and the edge of the workspace. */
private val PANEL_GUTTER = 16.dp

/** Shares of a width add up to slightly less than the whole. */
private val ROUNDING = 0.5.dp

fun resolveWorkspaceComposition(
    width: Dp,
    height: Dp,
    focus: PanelConstraints = PanelConstraints.Reading,
    browse: PanelConstraints? = null,
    inspector: PanelConstraints? = null,
    foldable: FoldableLayoutInfo = FoldableLayoutInfo(),
    origin: DpOffset = DpOffset.Zero,
    browseOnStart: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    centerLoneFocus: Boolean = false,
): WorkspaceComposition {
    val hinge = foldable.relativeTo(origin).hinge?.takeIf { it.isSeparating }
    val regions =
        when (hinge?.orientation) {
            FoldableHingeOrientation.Vertical -> {
                listOf(
                    PanelBounds(0.dp, 0.dp, hinge.bounds.left.coerceIn(0.dp, width), height),
                    PanelBounds(hinge.bounds.right.coerceIn(0.dp, width), 0.dp, (width - hinge.bounds.right).coerceAtLeast(0.dp), height),
                )
            }

            FoldableHingeOrientation.Horizontal -> {
                listOf(
                    PanelBounds(0.dp, 0.dp, width, hinge.bounds.top.coerceIn(0.dp, height)),
                    PanelBounds(
                        0.dp,
                        hinge.bounds.bottom.coerceIn(0.dp, height),
                        width,
                        (height - hinge.bounds.bottom).coerceAtLeast(0.dp),
                    ),
                )
            }

            else -> {
                emptyList()
            }
        }.map { it.inset(PANEL_GUTTER) }
    if (regions.size == 2) {
        return resolveHingeComposition(
            regions,
            focus,
            browse,
            (browseOnStart != (layoutDirection == LayoutDirection.Rtl)) && hinge?.orientation == FoldableHingeOrientation.Vertical,
            hinge?.orientation == FoldableHingeOrientation.Vertical,
            centerLoneFocus,
        )
    }
    val composition = resolveLinearComposition(width, height, focus, browse, inspector, browseOnStart, centerLoneFocus)
    if (layoutDirection == LayoutDirection.Ltr) return composition

    fun PanelBounds.mirror() = copy(x = width - x - this.width)
    return WorkspaceComposition(composition.focus.mirror(), composition.browse?.mirror(), composition.inspector?.mirror())
}

private fun resolveHingeComposition(
    regions: List<PanelBounds>,
    focus: PanelConstraints,
    browse: PanelConstraints?,
    browseFirst: Boolean,
    vertical: Boolean,
    centerLoneFocus: Boolean,
): WorkspaceComposition {
    val preferredFocus = if (browseFirst) regions[1] else regions[0]
    val preferredSupport = if (browseFirst) regions[0] else regions[1]
    val reverseFits =
        browse != null &&
            preferredFocus.width < focus.minimumWidth &&
            preferredSupport.width >= focus.minimumWidth &&
            preferredFocus.width >= browse.minimumWidth
    val focusRegion = if (reverseFits) preferredSupport else preferredFocus
    val supportingRegion = if (reverseFits) preferredFocus else preferredSupport
    if (browse != null &&
        focusRegion.width >= focus.minimumWidth &&
        supportingRegion.width >= browse.minimumWidth &&
        regions.all { it.height >= 180.dp }
    ) {
        // Each half of a vertical hinge is filled, so neither the navigation nor the fold has a gap beside it.
        return WorkspaceComposition(if (vertical) focusRegion else focusRegion.limitWidth(focus.maximumWidth), supportingRegion)
    }
    return WorkspaceComposition(regions.maxBy { it.width.value * it.height.value }.limitWidth(focus.maximumWidth, centerLoneFocus))
}

private fun resolveLinearComposition(
    width: Dp,
    height: Dp,
    focus: PanelConstraints,
    browse: PanelConstraints?,
    inspector: PanelConstraints?,
    browseOnStart: Boolean,
    centerLoneFocus: Boolean,
): WorkspaceComposition {
    val gutter = PANEL_GUTTER
    val available = width - gutter * 2
    val fitBrowse = height >= 212.dp && browse != null && available >= focus.minimumWidth + browse.minimumWidth + gutter
    val fitInspector =
        height >= 212.dp &&
            inspector != null &&
            available >= focus.minimumWidth + inspector.minimumWidth + gutter +
            (if (fitBrowse) browse.minimumWidth + gutter else 0.dp)
    if (!fitBrowse && !fitInspector) {
        val bounds = PanelBounds(0.dp, 0.dp, width, height)
        val wideBounds = PanelBounds(gutter, 0.dp, (width - gutter * 2).coerceAtLeast(0.dp), (height - gutter).coerceAtLeast(0.dp))
        return WorkspaceComposition((if (width >= 600.dp) wideBounds else bounds).limitWidth(focus.maximumWidth, centerLoneFocus))
    }
    val supporting = listOfNotNull(browse.takeIf { fitBrowse }, inspector.takeIf { fitInspector })
    var remaining = available - focus.minimumWidth - supporting.fold(0.dp) { total, constraint -> total + constraint.minimumWidth + gutter }

    fun supportingWidth(constraint: PanelConstraints): Dp {
        val target = constraint.preferredWidth.coerceAtMost(constraint.maximumWidth ?: constraint.preferredWidth)
        val extra = (target - constraint.minimumWidth).coerceAtLeast(0.dp).coerceAtMost(remaining)
        remaining -= extra
        return constraint.minimumWidth + extra
    }
    val browseWidth = browse?.takeIf { fitBrowse }?.let(::supportingWidth)
    val inspectorWidth = inspector?.takeIf { fitInspector }?.let(::supportingWidth)
    val focusWidth = available - (browseWidth?.plus(gutter) ?: 0.dp) - (inspectorWidth?.plus(gutter) ?: 0.dp)
    // WorkspaceAppBar owns the top spacing above workspace panels; do not duplicate gutter on top.
    val contentHeight = (height - gutter).coerceAtLeast(0.dp)
    var x = gutter

    fun nextBounds(panelWidth: Dp): PanelBounds = PanelBounds(x, 0.dp, panelWidth, contentHeight).also { x += panelWidth + gutter }
    val leadingBrowse = browseWidth?.takeIf { browseOnStart }?.let(::nextBounds)
    val focusBounds = nextBounds(focusWidth.coerceAtMost(focus.maximumWidth ?: focusWidth))
    val browseBounds = leadingBrowse ?: browseWidth?.let(::nextBounds)
    val inspectorBounds = inspectorWidth?.let(::nextBounds)
    return WorkspaceComposition(focusBounds, browseBounds, inspectorBounds)
}

private fun PanelBounds.inset(amount: Dp) =
    PanelBounds(
        x + amount,
        y + amount,
        (width - amount * 2).coerceAtLeast(0.dp),
        (height - amount * 2).coerceAtLeast(0.dp),
    )

private fun PanelBounds.limitWidth(
    maximum: Dp?,
    centered: Boolean = false,
): PanelBounds {
    val limited = if (maximum == null) width else width.coerceAtMost(maximum)
    return copy(x = if (centered) x + (width - limited) / 2 else x, width = limited)
}
