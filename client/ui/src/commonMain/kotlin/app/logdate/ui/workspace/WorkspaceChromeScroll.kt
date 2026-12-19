package app.logdate.ui.workspace

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Whether a phone's app bar and navigation bar step aside so the content has the whole screen.
 * They hide once the content has scrolled further into itself by [threshold] pixels and come back
 * as soon as it scrolls back the same distance, or when the content can scroll no further back.
 */
class WorkspaceChromeScroll(
    private val threshold: Float = DEFAULT_THRESHOLD_PX,
) {
    var hidden by mutableStateOf(false)
        private set

    private var travel = 0f

    val connection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                onScrolled(consumed.y, available.y)
                return Offset.Zero
            }
        }

    /** Records one scroll step: [consumed] moved the content, [available] was left at an end. */
    fun onScrolled(
        consumed: Float,
        available: Float,
    ) {
        // Reaching the top (content wants to move down but cannot) always brings the chrome back.
        if (available > 0f) {
            show()
            return
        }
        if (consumed == 0f) return
        if ((consumed < 0f) != (travel < 0f)) travel = 0f
        travel += consumed
        when {
            travel <= -threshold -> hidden = true
            travel >= threshold -> hidden = false
        }
    }

    fun show() {
        hidden = false
        travel = 0f
    }

    private companion object {
        const val DEFAULT_THRESHOLD_PX = 48f
    }
}

/** A fresh chrome state per destination, so switching destinations always shows the chrome. */
@Composable
fun rememberWorkspaceChromeScroll(key: Any?): WorkspaceChromeScroll = remember(key) { WorkspaceChromeScroll() }
