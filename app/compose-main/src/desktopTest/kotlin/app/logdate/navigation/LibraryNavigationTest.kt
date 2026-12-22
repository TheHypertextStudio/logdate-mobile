package app.logdate.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.library.navigation.MediaDetailRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class LibraryNavigationTest {
    private val first = Uuid.random()
    private val second = Uuid.random()
    private val stack = mutableListOf<NavKey>(HomeRoute)
    private val library = LibraryNavigation(stack, mutableStateOf(null), mutableStateOf(false), mutableStateOf(false))

    @Test
    fun choosingAnotherItemChangesWhatIsOpenSoBackAlwaysClosesIt() {
        library.open(first)
        library.open(second)

        assertEquals(listOf(HomeRoute, MediaDetailRoute(first.toString(), fromLibrary = true)), stack)
        assertEquals(second, library.openItem)
        stack.removeLast()
        assertNull(library.openItem, "Nothing is marked in the grid once the item is closed")
    }

    @Test
    fun backFromFullScreenReturnsToTheItemBesideTheGrid() {
        library.open(first)
        library.openFullScreen(first)
        library.onShown(second)
        stack.removeLast()

        assertEquals(2, stack.size)
        assertEquals(second, library.openItem, "A swipe while full screen carries back to the grid")
    }

    @Test
    fun leavingTheLibraryClosesWhatWasOpenInIt() {
        library.open(first)
        library.openFullScreen(first)
        library.onLeaveLibrary()

        assertEquals(listOf<NavKey>(HomeRoute), stack)
    }

    @Test
    fun leavingTheLibraryKeepsPagesThatAreNotItsOwn() {
        val found = MediaDetailRoute(first)
        stack += found
        library.onLeaveLibrary()

        assertEquals(listOf(HomeRoute, found), stack)
        assertNull(library.openItem)
    }

    @Test
    fun halfFoldingOpensTheNewestOnceAndUnfoldingClosesIt() {
        library.openForFold(first)
        assertEquals(first, library.openItem)

        stack.removeLast()
        library.openForFold(first)
        assertNull(library.openItem, "An item closed by hand stays closed until the next fold")

        library.onUnfolded()
        library.openForFold(first)
        library.onUnfolded()
        assertEquals(listOf<NavKey>(HomeRoute), stack)
    }

    @Test
    fun unfoldingKeepsAnItemThePersonMovedToOrChose() {
        library.openForFold(first)
        library.onShown(first)
        library.onShown(second)
        library.onUnfolded()
        assertEquals(second, library.openItem)

        stack.removeLast()
        library.openForFold(first)
        library.open(first)
        library.onUnfolded()
        assertEquals(first, library.openItem)
    }

    @Test
    fun halfFoldingKeepsAnItemThatIsAlreadyOpen() {
        library.open(second)
        library.openForFold(first)
        library.onUnfolded()

        assertEquals(second, library.openItem)
    }
}
