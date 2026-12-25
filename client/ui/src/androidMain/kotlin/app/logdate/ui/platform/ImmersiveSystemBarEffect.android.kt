package app.logdate.ui.platform

import android.app.Activity
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.WeakHashMap

/**
 * Keeps a window's bar icons light while any dark view is on it.
 *
 * One dark view can open another, and the first leaves only after the second has arrived. Counting them
 * puts the icons back when the last one goes, so the first doesn't turn them dark over the second.
 */
internal object DarkSystemBars {
    private class Shown(
        val lightStatusBars: Boolean,
        val lightNavigationBars: Boolean,
        var views: Int = 0,
    )

    private val windows = WeakHashMap<Window, Shown>()

    fun enter(window: Window) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        windows
            .getOrPut(window) { Shown(controller.isAppearanceLightStatusBars, controller.isAppearanceLightNavigationBars) }
            .views++
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    fun leave(window: Window) {
        val shown = windows[window] ?: return
        if (--shown.views > 0) return
        windows.remove(window)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = shown.lightStatusBars
        controller.isAppearanceLightNavigationBars = shown.lightNavigationBars
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
actual fun ImmersiveSystemBarEffect(barsVisible: Boolean) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window ?: return@DisposableEffect onDispose {}
        DarkSystemBars.enter(window)
        onDispose { DarkSystemBars.leave(window) }
    }
    DisposableEffect(barsVisible) {
        val window = (view.context as? Activity)?.window
        if (barsVisible || window == null) return@DisposableEffect onDispose {}
        val controller = WindowInsetsControllerCompat(window, view)
        val behavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = behavior
        }
    }
}
