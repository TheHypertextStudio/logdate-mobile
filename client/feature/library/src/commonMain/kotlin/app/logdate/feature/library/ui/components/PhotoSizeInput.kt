package app.logdate.feature.library.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.sign

/** Which way someone asked photos to change size. */
internal enum class PhotoSizeStep { Bigger, Smaller }

/**
 * Asks for bigger or smaller photos when someone pinches, scrolls with Ctrl or Cmd held, or presses
 * Ctrl or Cmd with plus or minus.
 *
 * One long pinch can take several steps. While two fingers are down nothing under them scrolls,
 * opens or gets picked.
 *
 * @param onStep Gets where the fingers or the pointer are, or null for the keyboard.
 */
@Composable
internal fun Modifier.photoSizeInput(onStep: (step: PhotoSizeStep, at: Offset?) -> Unit): Modifier {
    val step by rememberUpdatedState(onStep)
    val focus = remember { FocusRequester() }
    var takesFocus by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    return pointerInput(Unit) { awaitEachGesture { followPinch { direction, at -> step(direction, at) } } }
        .pointerInput(Unit) { followModifiedScroll { direction, at -> step(direction, at) } }
        .onPreviewKeyEvent { event ->
            val direction = event.photoSizeStep() ?: return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyDown) {
                // The focused photo is about to be replaced, and the next key press has to land here too.
                takesFocus = true
                focus.requestFocus()
                step(direction, null)
            }
            true
        }.focusRequester(focus)
        .focusProperties { canFocus = takesFocus }
        .onFocusChanged { state ->
            // Once focus moves on, this is no longer a stop for the Tab key.
            if (hasFocus && !state.isFocused) takesFocus = false
            hasFocus = state.isFocused
        }.focusTarget()
}

private suspend fun AwaitPointerEventScope.followPinch(onStep: (PhotoSizeStep, Offset) -> Unit) {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var zoom = 1f
    var pinching = false
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } >= 2) {
            pinching = true
            zoom *= event.calculateZoom()
            val direction =
                when {
                    zoom >= PINCH_PER_STEP -> PhotoSizeStep.Bigger
                    zoom <= 1 / PINCH_PER_STEP -> PhotoSizeStep.Smaller
                    else -> null
                }
            if (direction != null) {
                onStep(direction, event.calculateCentroid())
                zoom = 1f
            }
        }
        // The finger left behind after a pinch must not scroll or pick either.
        if (pinching) event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

private suspend fun PointerInputScope.followModifiedScroll(onStep: (PhotoSizeStep, Offset) -> Unit) {
    awaitPointerEventScope {
        var scrolled = 0f
        var lastStepAt = 0L
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Scroll) continue
            if (!event.keyboardModifiers.isCtrlPressed && !event.keyboardModifiers.isMetaPressed) {
                scrolled = 0f
                continue
            }
            val change = event.changes.first()
            change.consume()
            // A trackpad sends one pinch as many small scrolls that keep coming after the size changed.
            if (change.uptimeMillis - lastStepAt < SCROLL_REST_MILLIS) continue
            val delta = change.scrollDelta.y
            scrolled = if (sign(delta) == sign(scrolled)) scrolled + delta else delta
            if (abs(scrolled) >= SCROLL_PER_STEP) {
                onStep(if (scrolled < 0) PhotoSizeStep.Bigger else PhotoSizeStep.Smaller, change.position)
                scrolled = 0f
                lastStepAt = change.uptimeMillis
            }
        }
    }
}

private fun KeyEvent.photoSizeStep(): PhotoSizeStep? =
    when {
        !isCtrlPressed && !isMetaPressed -> null
        key == Key.Equals || key == Key.Plus || key == Key.NumPadAdd -> PhotoSizeStep.Bigger
        key == Key.Minus || key == Key.NumPadSubtract -> PhotoSizeStep.Smaller
        else -> null
    }

/** How far the fingers move apart, or together, before photos change size. */
private const val PINCH_PER_STEP = 1.3f

/** One notch of a mouse wheel. */
private const val SCROLL_PER_STEP = 1f
private const val SCROLL_REST_MILLIS = 250L
