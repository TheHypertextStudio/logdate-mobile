package app.logdate.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsVoiceOverRunning
import platform.UIKit.UIAccessibilityVoiceOverStatusDidChangeNotification

@Composable
actual fun rememberScreenReaderActive(): State<Boolean> {
    LocalScreenReaderOverride.current?.let { return rememberUpdatedState(it) }
    val state = remember { mutableStateOf(UIAccessibilityIsVoiceOverRunning()) }
    DisposableEffect(Unit) {
        val token =
            NSNotificationCenter.defaultCenter.addObserverForName(
                name = UIAccessibilityVoiceOverStatusDidChangeNotification,
                `object` = null,
                queue = NSOperationQueue.mainQueue,
            ) { _: NSNotification? ->
                state.value = UIAccessibilityIsVoiceOverRunning()
            }
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(token)
        }
    }
    return state
}
