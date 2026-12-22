package app.logdate.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf

/** Explicit screen reader state for previews and tests. */
val LocalScreenReaderOverride = staticCompositionLocalOf<Boolean?> { null }

/**
 * Whether someone is exploring the screen by touch, with TalkBack on Android or VoiceOver on iOS.
 * Controls that step aside on scroll stay put for them, because a control that has left the screen
 * cannot be found by touch.
 *
 * Desktop returns a constant `false`: it has no signal for this.
 */
@Composable
expect fun rememberScreenReaderActive(): State<Boolean>
