package app.logdate.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.touchShortcut
import app.logdate.ui.platform.rememberScreenReaderActive
import kotlinx.coroutines.delay
import logdate.client.ui.generated.resources.Res
import logdate.client.ui.generated.resources.media_show_controls
import org.jetbrains.compose.resources.stringResource

/** Player controls that get out of the way while something plays. Create it with [rememberAutoHidingControls]. */
@Stable
class AutoHidingControls internal constructor() {
    var visible by mutableStateOf(true)
        internal set
    internal var interactions by mutableIntStateOf(0)

    /** Shows the controls and restarts the wait. Call it whenever someone uses a control. */
    fun keepVisible() {
        visible = true
        interactions++
    }

    internal fun hide() {
        visible = false
    }
}

/**
 * Hides player controls a few seconds after the last touch while [isPlaying].
 *
 * They stay on screen while a screen reader is on, and wait longer for anyone who set a longer
 * "time to take action" on their phone. A control that vanishes can't be found by ear or by switch.
 */
@Composable
fun rememberAutoHidingControls(isPlaying: Boolean): AutoHidingControls {
    val controls = remember { AutoHidingControls() }
    val screenReaderOn by rememberScreenReaderActive()
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(isPlaying, controls.visible, controls.interactions, screenReaderOn) {
        if (screenReaderOn) {
            controls.visible = true
        } else if (isPlaying && controls.visible) {
            val wait =
                accessibilityManager?.calculateRecommendedTimeoutMillis(CONTROLS_WAIT_MS, containsControls = true) ?: CONTROLS_WAIT_MS
            delay(wait)
            controls.hide()
        }
    }
    return controls
}

/**
 * Lets a tap on the player show or hide its [controls].
 *
 * While they are hidden, this is a button named "Show controls" that a keyboard or switch can reach.
 */
@Composable
fun Modifier.togglesControls(controls: AutoHidingControls): Modifier =
    if (controls.visible) {
        touchShortcut(controls, controls::hide)
    } else {
        clickableButton(
            interactionSource = null,
            indication = null,
            onClickLabel = stringResource(Res.string.media_show_controls),
            onClick = controls::keepVisible,
        )
    }

private const val CONTROLS_WAIT_MS = 4_000L
