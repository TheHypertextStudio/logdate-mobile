package app.logdate.wear.capture

import android.content.Context
import android.view.accessibility.AccessibilityManager

/**
 * How long an offer that goes away, such as Undo, stays on screen.
 *
 * Someone who listens to the screen or uses a switch needs more time to reach a button than someone
 * who sees it appear, so every timed offer asks here first.
 */
fun interface TimeToAct {
    /** [usualMs], or longer for someone who needs more time. */
    fun forOffer(usualMs: Long): Long

    companion object {
        val Usual = TimeToAct { it }
    }
}

/** Follows the watch's "time to take action" setting, and gives a screen reader [SCREEN_READER_MS] at least. */
class AccessibleTimeToAct(
    context: Context,
) : TimeToAct {
    private val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    override fun forOffer(usualMs: Long): Long {
        val manager = manager ?: return usualMs
        val chosen = manager.getRecommendedTimeoutMillis(usualMs.toInt(), CONTENT).toLong()
        return if (manager.isTouchExplorationEnabled) maxOf(chosen, SCREEN_READER_MS) else chosen
    }

    companion object {
        const val SCREEN_READER_MS = 30_000L
        private const val CONTENT = AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT
    }
}
