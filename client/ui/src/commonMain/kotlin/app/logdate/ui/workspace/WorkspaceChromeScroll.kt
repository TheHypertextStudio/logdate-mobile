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
 * Whether a phone's app bar and bottom navigation step aside so the content has the whole screen.
 *
 * - They hide once the content has scrolled further into itself by [threshold] pixels.
 * - They return once it scrolls back by the same distance, or when it can scroll no further back.
 * - Reaching the end of the content does not bring them back.
 * - Content that settles the other way after a drag, as a snapping list does, leaves them as they are.
 *
 * This covers Home's two bars only. Bars on other screens decide for themselves when to show.
 *
 * [WorkspaceScaffold] owns the one instance and attaches [connection] around its content.
 *
 * @param threshold How far, in pixels, the content scrolls one way before the bars hide or return.
 */
class WorkspaceChromeScroll(
    private val threshold: Float = DEFAULT_THRESHOLD_PX,
) {
    /** While off, the bars stay on screen however far the content scrolls. */
    var enabled by mutableStateOf(true)

    private var away by mutableStateOf(false)

    /** Whether the bars are off screen, or on their way off. */
    val hidden: Boolean get() = enabled && away

    private var travel = 0f
    private var dragDirection = 0f

    /** Watches the scrolling content inside it. It never takes any of the scroll for itself. */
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

    /** Brings the bars back at once, wherever the content is. */
    fun show() {
        away = false
        travel = 0f
    }

    private companion object {
        const val DEFAULT_THRESHOLD_PX = 48f
    }
}

/**
 * Remembers the [WorkspaceChromeScroll] for one destination.
 *
 * The bars never hide while a screen reader is on, because a control that has left the screen can't
 * be found by touch.
 *
 * @param key The destination on screen. A new one starts with the bars showing.
 * @param allowed Whether the bars may hide at all. Off for rails, which take no height from content.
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
