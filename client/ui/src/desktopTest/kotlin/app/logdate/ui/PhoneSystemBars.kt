@file:OptIn(InternalComposeUiApi::class)

package app.logdate.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets

internal const val STATUS_BAR = 48
internal const val GESTURE_BAR = 24

/** Shows [content] as on a device with a status bar and a gesture bar, in pixels, which a desktop window has none of. */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun WithPhoneSystemBars(
    statusBar: Int = STATUS_BAR,
    content: @Composable () -> Unit,
) {
    val bars = remember(statusBar) { PhoneBars(statusBar) }
    CompositionLocalProvider(LocalPlatformWindowInsets provides bars, content = content)
}

private class PhoneBars(
    statusBar: Int,
) : PlatformWindowInsets {
    override val statusBars = PlatformInsets(0, statusBar, 0, 0)
    override val navigationBars = PlatformInsets(0, 0, 0, GESTURE_BAR)
    override val systemBars = PlatformInsets(0, statusBar, 0, GESTURE_BAR)
}
