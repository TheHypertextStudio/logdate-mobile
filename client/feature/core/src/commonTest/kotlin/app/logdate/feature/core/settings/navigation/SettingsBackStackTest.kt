package app.logdate.feature.core.settings.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import app.logdate.feature.core.profile.navigation.ProfileRoute
import kotlin.test.Test
import kotlin.test.assertEquals

private object HomeKey : NavKey

class SettingsBackStackTest {
    private val root = SettingsRoute()

    private fun stack(vararg keys: NavKey) = NavBackStack<NavKey>(*keys)

    @Test
    fun closingACategoryBesideTheListLeavesSettingsWithTheRoot() {
        val stack = stack(HomeKey, root, MemoriesSettingsRoute)

        stack.closeSettingsPage(twoPanes = true)

        assertEquals(listOf<NavKey>(HomeKey), stack.toList())
    }

    @Test
    fun closingACategoryWithOnePaneReturnsToTheList() {
        val stack = stack(HomeKey, root, MemoriesSettingsRoute)

        stack.closeSettingsPage(twoPanes = false)

        assertEquals(listOf(HomeKey, root), stack.toList())
    }

    @Test
    fun closingANestedPageBesideTheListReturnsToItsCategory() {
        val stack = stack(HomeKey, root, AccountSettingsRoute, SignInMethodsRoute)

        stack.closeSettingsPage(twoPanes = true)

        assertEquals(listOf(HomeKey, root, AccountSettingsRoute), stack.toList())
    }

    @Test
    fun closingAPageThatIsNotACategoryOnlyClosesThatPage() {
        val stack = stack(HomeKey, root, ProfileRoute)

        stack.closeSettingsPage(twoPanes = true)

        assertEquals(listOf(HomeKey, root), stack.toList())
    }

    @Test
    fun closingADirectLinkedCategoryLeavesTheStackBeneathIt() {
        val stack = stack(HomeKey, MemoriesSettingsRoute)

        stack.closeSettingsPage(twoPanes = true)

        assertEquals(listOf<NavKey>(HomeKey), stack.toList())
    }

    @Test
    fun leavingSettingsClosesEveryPageAndTheRoot() {
        val stack = stack(HomeKey, root, AccountSettingsRoute, SignInMethodsRoute)

        stack.leaveSettings()

        assertEquals(listOf<NavKey>(HomeKey), stack.toList())
    }

    @Test
    fun leavingSettingsFromTheRootAloneClosesTheRoot() {
        val stack = stack(HomeKey, root)

        stack.leaveSettings()

        assertEquals(listOf<NavKey>(HomeKey), stack.toList())
    }

    @Test
    fun closingSettingsNeverEmptiesTheBackStack() {
        val closed = stack(MemoriesSettingsRoute)
        closed.closeSettingsPage(twoPanes = true)
        assertEquals(listOf<NavKey>(MemoriesSettingsRoute), closed.toList())

        val left = stack(root, MemoriesSettingsRoute)
        left.leaveSettings()
        assertEquals(listOf<NavKey>(root), left.toList())
    }

    @Test
    fun theFirstCategoryOpensBesideTheRootOnce() {
        val stack = stack(HomeKey, root)

        stack.openDefaultSettingsCategory(MemoriesSettingsRoute)
        stack.openDefaultSettingsCategory(MemoriesSettingsRoute)

        assertEquals(listOf(HomeKey, root, MemoriesSettingsRoute), stack.toList())
    }

    @Test
    fun theFirstCategoryNeverReplacesAPageThePersonChose() {
        val stack = stack(HomeKey, root, PrivacySettingsRoute)

        stack.openDefaultSettingsCategory(MemoriesSettingsRoute)

        assertEquals(listOf(HomeKey, root, PrivacySettingsRoute), stack.toList())
    }

    @Test
    fun choosingAnotherCategoryReplacesThePageWithoutDuplicates() {
        val stack = stack(HomeKey, root, MemoriesSettingsRoute)

        stack.navigateToSettingsCategory(PrivacySettingsRoute)
        stack.navigateToSettingsCategory(PrivacySettingsRoute)

        assertEquals(listOf(HomeKey, root, PrivacySettingsRoute), stack.toList())
    }

    @Test
    fun choosingACategoryFromANestedPageReplacesTheWholeCategoryStack() {
        val stack = stack(HomeKey, root, AccountSettingsRoute, SignInMethodsRoute)

        stack.navigateToSettingsCategory(PrivacySettingsRoute)

        assertEquals(listOf(HomeKey, root, PrivacySettingsRoute), stack.toList())
    }
}
