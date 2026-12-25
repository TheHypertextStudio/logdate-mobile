package app.logdate.navigation

import androidx.navigation3.runtime.NavKey

/**
 * Leaves the page on top. The last page stays, because navigation can't show an empty back stack.
 *
 * Two requests to leave can arrive before the first one is drawn, such as a second Back during the
 * page's exit animation. The second one must not take away the page beneath.
 */
internal fun MutableList<NavKey>.goBack() {
    if (size > 1) removeAt(lastIndex)
}
