package app.logdate.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed

/**
 * Calls [onDragOut] when a press turns into dragging the content away: a finger or stylus held past
 * the long-press timeout and then moved past the touch slop, or a mouse moved past it with the
 * primary button down.
 *
 * Watches the [PointerEventPass.Initial] pass and consumes nothing, so the content keeps its own tap
 * and long press, and a finger that moves before the timeout still scrolls.
 */
internal suspend fun PointerInputScope.detectDragOut(onDragOut: (start: Offset) -> Unit) =
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.type == PointerType.Mouse) {
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
        } else if (endsBeforeLongPress(down)) {
            return@awaitEachGesture
        }
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) return@awaitEachGesture
            if (movedPastSlop(change, down)) {
                onDragOut(down.position)
                return@awaitEachGesture
            }
        }
    }

/** True when the press lifts, or moves past the touch slop, before the long-press timeout. */
internal suspend fun AwaitPointerEventScope.endsBeforeLongPress(down: PointerInputChange): Boolean =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var ended = false
        while (!ended) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            ended = change == null || !change.pressed || movedPastSlop(change, down)
        }
        true
    } ?: false

internal fun AwaitPointerEventScope.movedPastSlop(
    change: PointerInputChange,
    down: PointerInputChange,
): Boolean = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
