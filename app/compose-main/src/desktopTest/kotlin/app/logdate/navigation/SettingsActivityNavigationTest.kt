package app.logdate.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.settings.navigation.AccountSettingsRoute
import app.logdate.feature.core.settings.navigation.MemoriesSettingsRoute
import app.logdate.feature.core.settings.navigation.PrivacySettingsRoute
import app.logdate.feature.core.settings.navigation.SETTINGS_CATEGORIES_METADATA_KEY
import app.logdate.feature.core.settings.navigation.SettingsActivityCategories
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.core.settings.navigation.SignInMethodsRoute
import app.logdate.feature.core.settings.navigation.closeSettingsPage
import app.logdate.feature.core.settings.navigation.navigateToSettingsCategory
import app.logdate.feature.core.settings.navigation.openDefaultSettingsCategory
import app.logdate.navigation.scenes.SettingsActivitySceneStrategy
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.routeClass
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.theme.LogDateTheme
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private const val LIST = "settings_list"
private const val PAGE = "settings_page"
private const val SELECTED = "settings_selected"

/**
 * Settings on the real [NavDisplay] with the real scene strategy: which entries show, what the
 * back stack looks like after the window changes shape, and what Back leaves behind.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsActivityNavigationTest {
    private val root = SettingsRoute()

    @Test
    fun theRootAloneWithOnePaneIsTheListAndOpensNoPage() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val stack = NavBackStack<NavKey>(HomeRoute, root)
            showSettings(stack) { false }

            onAllNodesWithTag(LIST).assertCountEquals(1)
            onAllNodesWithTag(PAGE).assertCountEquals(0)
            assertEquals(listOf(HomeRoute, root), stack.toList())
        }

    @Test
    fun theRootWithRoomForTwoPanesOpensTheFirstCategoryOnceBesideTheList() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root)
            showSettings(stack) { true }
            waitForIdle()
            waitForIdle()

            assertEquals(listOf(HomeRoute, root, MemoriesSettingsRoute), stack.toList())
            onAllNodesWithTag(LIST).assertCountEquals(1)
            onNodeWithTag(PAGE).assertExists()
            assertSelected("memories")
        }

    @Test
    fun aWindowThatGrowsFromOnePaneToTwoOpensTheFirstCategoryOnce() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root)
            var twoPanes by mutableStateOf(false)
            showSettings(stack) { twoPanes }
            onAllNodesWithTag(PAGE).assertCountEquals(0)

            runOnIdle { twoPanes = true }
            waitForIdle()
            waitForIdle()

            assertEquals(listOf(HomeRoute, root, MemoriesSettingsRoute), stack.toList())
            assertSelected("memories")
        }

    @Test
    fun aWindowThatShrinksFromTwoPanesToOneLeavesTheCategoryOnTopWithTheListBeneath() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root, MemoriesSettingsRoute)
            var twoPanes by mutableStateOf(true)
            showSettings(stack) { twoPanes }
            onAllNodesWithTag(LIST).assertCountEquals(1)

            runOnIdle { twoPanes = false }
            waitForIdle()

            assertEquals(listOf(HomeRoute, root, MemoriesSettingsRoute), stack.toList())
            onAllNodesWithTag(LIST).assertCountEquals(0)
            onNodeWithTag(PAGE).assertExists()
        }

    @Test
    fun backFromTheListAfterShrinkingReturnsToTheListWithoutReopeningAPage() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root, MemoriesSettingsRoute)
            var twoPanes by mutableStateOf(true)
            showSettings(stack) { twoPanes }
            runOnIdle { twoPanes = false }
            waitForIdle()

            runOnIdle { stack.closeSettingsPage(twoPanes = false) }
            waitForIdle()
            waitForIdle()

            assertEquals(listOf(HomeRoute, root), stack.toList())
            onAllNodesWithTag(LIST).assertCountEquals(1)
            onAllNodesWithTag(PAGE).assertCountEquals(0)
        }

    @Test
    fun closingTheCategoryBesideTheListLeavesSettingsAndDoesNotReopenIt() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root, MemoriesSettingsRoute)
            showSettings(stack) { true }

            runOnIdle { stack.closeSettingsPage(twoPanes = true) }
            waitForIdle()
            waitForIdle()

            assertEquals(listOf<NavKey>(HomeRoute), stack.toList())
            onAllNodesWithTag(LIST).assertCountEquals(0)
        }

    @Test
    fun aCategoryOpenedWithoutARootBeneathStillShowsTheListPane() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(AccountSettingsRoute)
            showSettings(stack) { true }
            waitForIdle()

            assertEquals(listOf<NavKey>(AccountSettingsRoute), stack.toList())
            onAllNodesWithTag(LIST).assertCountEquals(1)
            assertSelected("account")
        }

    @Test
    fun choosingAnotherCategoryBesideTheListReplacesThePageAndMovesTheSelection() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root, MemoriesSettingsRoute)
            showSettings(stack) { true }

            runOnIdle { stack.navigateToSettingsCategory(PrivacySettingsRoute) }
            waitForIdle()

            assertEquals(listOf(HomeRoute, root, PrivacySettingsRoute), stack.toList())
            assertSelected("privacy")
            onAllNodesWithTag(PAGE).assertCountEquals(1)
        }

    @Test
    fun aPageNestedUnderACategoryKeepsTheParentCategorySelected() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val stack = NavBackStack<NavKey>(HomeRoute, root, AccountSettingsRoute, SignInMethodsRoute)
            showSettings(stack) { true }
            waitForIdle()

            assertSelected("account")
            assertEquals(listOf(HomeRoute, root, AccountSettingsRoute, SignInMethodsRoute), stack.toList())
        }

    @Test
    fun backBesideTheListSkipsTheRootAndBackWithOnePaneStopsAtIt() {
        val entries = settingsEntryProvider()
        val stack = listOf<NavKey>(HomeRoute, root, MemoriesSettingsRoute).map(entries)

        assertEquals(listOf(HomeRoute::class), previousStack(stack, twoPanes = true))
        assertEquals(listOf(HomeRoute::class, SettingsRoute::class), previousStack(stack, twoPanes = false))
    }

    @Test
    fun backFromANestedPageBesideTheListReturnsToItsCategory() {
        val entries = settingsEntryProvider()
        val stack = listOf<NavKey>(HomeRoute, root, AccountSettingsRoute, SignInMethodsRoute).map(entries)

        assertEquals(
            listOf(HomeRoute::class, SettingsRoute::class, AccountSettingsRoute::class),
            previousStack(stack, twoPanes = true),
        )
    }

    @Test
    fun backFromADirectLinkedCategoryHasNothingBeneathIt() {
        val entries = settingsEntryProvider()
        val stack = listOf<NavKey>(AccountSettingsRoute).map(entries)

        assertEquals(emptyList(), previousStack(stack, twoPanes = true))
    }

    @Test
    fun theRootWithoutRoomForTwoPanesIsNotComposedAsAScene() {
        val entries = settingsEntryProvider()
        val stack = listOf<NavKey>(HomeRoute, root).map(entries)

        assertEquals(null, strategy(twoPanes = false).scene(stack))
        assertNotNull(strategy(twoPanes = true).scene(stack))
    }

    @Test
    fun sceneKeysStayTheSameAcrossCategoriesBesideTheListSoTheListKeepsItsState() {
        val entries = settingsEntryProvider()
        val first = strategy(twoPanes = true).scene(listOf<NavKey>(HomeRoute, root, MemoriesSettingsRoute).map(entries))
        val second = strategy(twoPanes = true).scene(listOf<NavKey>(HomeRoute, root, PrivacySettingsRoute).map(entries))

        assertEquals(first?.key, second?.key)
    }

    private fun previousStack(
        stack: List<NavEntry<NavKey>>,
        twoPanes: Boolean,
    ): List<KClass<out NavKey>?> = strategy(twoPanes).scene(stack)!!.previousEntries.map { it.routeClass() }

    private fun strategy(twoPanes: Boolean) = SettingsActivitySceneStrategy<NavKey>({ twoPanes })

    private fun SettingsActivitySceneStrategy<NavKey>.scene(entries: List<NavEntry<NavKey>>) =
        with(this) { SceneStrategyScope<NavKey>().calculateScene(entries) }

    private fun settingsEntryProvider(): (NavKey) -> NavEntry<NavKey> =
        entryProvider {
            registerSettingsEntries(categories())
        }

    private fun ComposeUiTest.assertSelected(section: String) {
        onNodeWithTag(SELECTED).assertExists()
        onNodeWithTag(SELECTED).assertTextEquals("selected=$section")
    }

    private fun ComposeUiTest.showSettings(
        stack: NavBackStack<NavKey>,
        twoPanes: () -> Boolean,
    ) {
        setContent {
            LogDateTheme {
                val fits = twoPanes()
                val strategy =
                    remember(fits) {
                        SettingsActivitySceneStrategy<NavKey>(
                            supportsDualPane = { fits },
                            openFirstCategory = { stack.openDefaultSettingsCategory(it) },
                        )
                    }
                NavDisplay(
                    backStack = stack,
                    onBack = { stack.removeLastOrNull() },
                    sceneStrategies = listOf(strategy),
                    entryProvider = entryProvider { registerSettingsEntries(categories()) },
                )
            }
        }
    }
}

private fun categories() =
    SettingsActivityCategories(firstCategory = { MemoriesSettingsRoute }) { section ->
        Box(Modifier.fillMaxSize().testTag(LIST)) {
            Text("selected=$section", Modifier.testTag(SELECTED))
        }
    }

private fun EntryProviderScope<NavKey>.registerSettingsEntries(categories: SettingsActivityCategories) {
    taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
    taggedEntry<SettingsRoute>(
        ActivityPresentation.SettingsRoot.asMetadata() + (SETTINGS_CATEGORIES_METADATA_KEY to categories),
    ) { Box(Modifier.fillMaxSize().testTag(LIST)) }
    page<MemoriesSettingsRoute>("memories", categories)
    page<PrivacySettingsRoute>("privacy", categories)
    page<AccountSettingsRoute>("account", categories)
    page<SignInMethodsRoute>("account", categories)
}

private inline fun <reified K : NavKey> EntryProviderScope<NavKey>.page(
    section: String,
    categories: SettingsActivityCategories,
) {
    taggedEntry<K>(
        ActivityPresentation.SettingsDetail(section).asMetadata() + (SETTINGS_CATEGORIES_METADATA_KEY to categories),
    ) { Box(Modifier.fillMaxSize().testTag(PAGE)) }
}
