@file:Suppress("ktlint:standard:function-naming")

package app.logdate.ui.workspace

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets a destination put its own bar where a phone's navigation bar sits, so the two never stack.
 * [WorkspaceScaffold] owns one and hides the navigation bar while it is [active]. A navigation rail
 * stays, because it is beside the content.
 */
@Stable
class WorkspaceNavigationCover {
    private var requests by mutableIntStateOf(0)

    val active: Boolean get() = requests > 0

    internal fun request() {
        requests++
    }

    internal fun release() {
        requests--
    }
}

val LocalWorkspaceNavigationCover = staticCompositionLocalOf<WorkspaceNavigationCover?> { null }

/** Hides the phone navigation bar while [active] and this stays on screen. Does nothing outside a workspace. */
@Composable
fun CoverWorkspaceNavigation(active: Boolean) {
    val cover = LocalWorkspaceNavigationCover.current
    DisposableEffect(cover, active) {
        if (active) cover?.request()
        onDispose { if (active) cover?.release() }
    }
}
