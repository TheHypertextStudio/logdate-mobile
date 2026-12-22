package app.logdate.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.library.navigation.MediaDetailRoute
import kotlin.uuid.Uuid

/**
 * Opens and closes photos, videos and recordings from the Library.
 *
 * One item is open at a time. Choosing another while one is open changes what is shown instead of
 * adding a page, so Back always closes it.
 */
internal class LibraryNavigation(
    private val backStack: MutableList<NavKey>,
    selected: MutableState<String?>,
    openedByFold: MutableState<Boolean>,
    offeredForFold: MutableState<Boolean>,
) {
    private var selected by selected
    private var openedByFold by openedByFold
    private var offeredForFold by offeredForFold

    /** The item that is open, or null when none is. */
    val openItem: Uuid?
        get() = selected?.takeIf { hasOpenItem }?.let(Uuid::parse)

    private val hasOpenItem: Boolean
        get() = backStack.any { it is MediaDetailRoute && it.fromLibrary }

    /** Opens [id], or changes the open item to it. */
    fun open(id: Uuid) {
        selected = id.toString()
        openedByFold = false
        if (!hasOpenItem) backStack.add(MediaDetailRoute(id.toString(), fromLibrary = true))
    }

    /** Gives the item open beside the grid the whole screen. Back returns it to its place. */
    fun openFullScreen(id: Uuid) {
        selected = id.toString()
        openedByFold = false
        backStack.add(MediaDetailRoute(id.toString(), fromLibrary = true))
    }

    /** Records that the open item is now [id], such as after a swipe. */
    fun onShown(id: Uuid) {
        if (selected == id.toString()) return
        selected = id.toString()
        openedByFold = false
    }

    /**
     * Fills the empty half of a device that was just half folded with [newest]. This happens once
     * each time it is folded, so closing the item leaves it closed.
     */
    fun openForFold(newest: Uuid) {
        if (offeredForFold) return
        offeredForFold = true
        if (hasOpenItem) return
        open(newest)
        openedByFold = true
    }

    /** Closes an item that opened only because the device was half folded, unless it has been used since. */
    fun onUnfolded() {
        offeredForFold = false
        if (openedByFold) close()
    }

    /** Closes the open item because another of Home's lists is taking the Library's place. */
    fun onLeaveLibrary() {
        offeredForFold = false
        close()
    }

    private fun close() {
        openedByFold = false
        while ((backStack.lastOrNull() as? MediaDetailRoute)?.fromLibrary == true) backStack.removeLastOrNull()
    }
}

/** @param gridLeavesHalfEmpty whether the device is half folded with room for an open item on the half without the grid. */
@Composable
internal fun rememberLibraryNavigation(
    backStack: MutableList<NavKey>,
    gridLeavesHalfEmpty: Boolean,
): LibraryNavigation {
    val selected = rememberSaveable { mutableStateOf<String?>(null) }
    val openedByFold = rememberSaveable { mutableStateOf(false) }
    val offeredForFold = rememberSaveable { mutableStateOf(false) }
    val navigation = remember(backStack) { LibraryNavigation(backStack, selected, openedByFold, offeredForFold) }
    LaunchedEffect(navigation, gridLeavesHalfEmpty) { if (!gridLeavesHalfEmpty) navigation.onUnfolded() }
    return navigation
}
