package app.logdate.ui.workspace

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import app.logdate.ui.platform.rememberScreenReaderActive
import kotlin.math.sign

/**
 * Whether a phone's app bar and navigation bar step aside so the content has the whole screen.
 * They hide once the content has scrolled further into itself by [threshold] pixels and come back
 * as soon as it scrolls back the same distance, or when the content can scroll no further back.
 * Content that settles the other way after a drag, as a snapping list does, leaves them as they are.
 */
class WorkspaceChromeScroll(
    private val threshold: Float = DEFAULT_THRESHOLD_PX,
) {
    /** While off, the bars stay on screen however far the content scrolls. */
    var enabled by mutableStateOf(true)

    private var away by mutableStateOf(false)

    val hidden: Boolean get() = enabled && away

    private var travel = 0f
    private var dragDirection = 0f

    val connection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                onScrolled(consumed.y, available.y, dragged = source == NestedScrollSource.UserInput)
                return Offset.Zero
            }
        }

    /**
     * Records one scroll step: [consumed] moved the content, [available] was left at an end, and
     * [dragged] says whether the person moved it or it was still settling after they let go.
     */
    fun onScrolled(
        consumed: Float,
        available: Float,
        dragged: Boolean = true,
    ) {
        // Reaching the top (content wants to move down but cannot) always brings the chrome back.
        if (available > 0f) {
            show()
            return
        }
        if (consumed == 0f) return
        if (dragged) dragDirection = sign(consumed)
        if (!dragged && sign(consumed) != dragDirection) return
        if ((consumed < 0f) != (travel < 0f)) travel = 0f
        travel += consumed
        when {
            travel <= -threshold -> away = true
            travel >= threshold -> away = false
        }
    }

    fun show() {
        away = false
        travel = 0f
    }

    private companion object {
        const val DEFAULT_THRESHOLD_PX = 48f
    }
}

/**
 * A fresh chrome state per destination, so switching destinations always shows the chrome. It hides
 * only where [allowed], and never while a screen reader is on.
 */
@Composable
fun rememberWorkspaceChromeScroll(
    key: Any?,
    allowed: Boolean = true,
): WorkspaceChromeScroll =
    remember(key) { WorkspaceChromeScroll() }.also { chrome ->
        val screenReader by rememberScreenReaderActive()
        SideEffect { chrome.enabled = allowed && !screenReader }
    }
