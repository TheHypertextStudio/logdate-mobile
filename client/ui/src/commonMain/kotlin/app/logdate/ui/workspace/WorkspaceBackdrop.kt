package app.logdate.ui.workspace

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Lets a destination's visual, such as a map, fill a phone's screen behind the app bar and the status bar.
 * [WorkspaceScaffold] owns one while its navigation is a bar below the content. It is null beside a rail and in a
 * desktop window, where the visual keeps its own panel.
 */
@Stable
class WorkspaceBackdrop internal constructor() {
    private var requests by mutableIntStateOf(0)
    private var shownAppBarHeight by mutableIntStateOf(0)
    private var appBarHeight by mutableIntStateOf(0)

    /** The status bar above the app bar. */
    internal var systemTop by mutableStateOf(0.dp)

    /** Whether a visual is behind the app bar now. */
    val active: Boolean get() = requests > 0

    /** How far above the content the screen starts, given the status bar's height in pixels. */
    internal fun reach(systemTop: Int): Int = systemTop + appBarHeight

    /** The app bar's full height in pixels, which stays the same while the bar is away. */
    internal val clearance: Int get() = shownAppBarHeight

    /** Records the app bar's [height] in pixels as it is measured, before the content below it. */
    internal fun onAppBarMeasured(height: Int) {
        appBarHeight = height
        shownAppBarHeight = maxOf(shownAppBarHeight, height)
    }

    internal fun request() {
        requests++
    }

    internal fun release() {
        requests--
    }
}

val LocalWorkspaceBackdrop = staticCompositionLocalOf<WorkspaceBackdrop?> { null }

/** Tells the app bar a visual is behind it while [active] and this stays on screen. */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun FillBehindAppBar(
    backdrop: WorkspaceBackdrop?,
    active: Boolean,
) {
    DisposableEffect(backdrop, active) {
        if (active) backdrop?.request()
        onDispose { if (active) backdrop?.release() }
    }
}

/** The room the app bar, the supporting panel and a cutout take over the visual behind them. */
val LocalSupportingOverlap = compositionLocalOf<PaddingValues> { PaddingValues(0.dp) }

/** Keeps controls over the visual clear of what covers its top and sides. A sheet may still cover the bottom. */
@Composable
fun Modifier.clearOfSupportingOverlap(): Modifier {
    val overlap = LocalSupportingOverlap.current
    return absolutePadding(
        left = overlap.calculateLeftPadding(LayoutDirection.Ltr),
        top = overlap.calculateTopPadding(),
        right = overlap.calculateRightPadding(LayoutDirection.Ltr),
    )
}

/** What a supporting panel at [panel] covers of a visual [width] wide, on the side of the screen it is nearer. */
internal fun supportingSideOverlap(
    panel: PanelBounds?,
    width: Dp,
): PanelSideInsets =
    when {
        panel == null -> PanelSideInsets()
        panel.x + panel.width / 2 >= width / 2 -> PanelSideInsets(right = (width - panel.x).coerceAtLeast(0.dp))
        else -> PanelSideInsets(left = panel.x + panel.width)
    }
