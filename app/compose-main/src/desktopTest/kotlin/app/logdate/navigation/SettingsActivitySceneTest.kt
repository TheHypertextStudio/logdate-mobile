package app.logdate.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.settings.navigation.AccountSettingsRoute
import app.logdate.feature.core.settings.navigation.PrivacySettingsRoute
import app.logdate.feature.core.settings.navigation.SETTINGS_CATEGORIES_METADATA_KEY
import app.logdate.feature.core.settings.navigation.SETTINGS_CATEGORY_ROOT_METADATA_KEY
import app.logdate.feature.core.settings.navigation.SettingsActivityCategories
import app.logdate.feature.core.settings.navigation.SettingsRoute
import app.logdate.feature.core.settings.ui.PrivacySettingsContent
import app.logdate.navigation.scenes.SettingsActivitySceneStrategy
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldablePaneBounds
import app.logdate.ui.foldable.FoldableSplitLayout
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SettingsActivitySceneTest {
    @Test
    fun wideSettingsComposesCategoriesBesideDetailWithoutHomeOrOverviewDuplication() = verifyLayout(1280, false)

    @Test
    fun directLinkedDetailHasCategoriesWithoutSyntheticRoot() = verifyLayout(1280, true)

    @Test
    fun compactSettingsKeepsDetailFullscreenAndBackReturnsToRoot() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val root = SettingsRoute()
            val stack = mutableStateListOf<NavKey>(HomeRoute, root, PrivacySettingsRoute)
            setContent {
                LogDateTheme {
                    NavDisplay(
                        backStack = stack,
                        onBack = { stack.removeLastOrNull() },
                        sceneStrategies = listOf(SettingsActivitySceneStrategy<NavKey>({ true })),
                        entryProvider =
                            entryProvider {
                                taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
                                taggedEntry<SettingsRoute>(ActivityPresentation.SettingsRoot.asMetadata()) {
                                    Box(Modifier.testTag("overview"))
                                }
                                taggedEntry<PrivacySettingsRoute>(detailMetadata("privacy")) {
                                    Box(Modifier.fillMaxSize().testTag("detail")) {
                                        PrivacySettingsContent(
                                            onBack = { stack.removeLastOrNull() },
                                            onSetBiometricsEnabled = {},
                                            isBiometricsEnabled = true,
                                        )
                                    }
                                }
                            },
                    )
                }
            }
            onAllNodesWithTag("categories").assertCountEquals(0)
            assertEquals(411f, onNodeWithTag("detail").fetchSemanticsNode().boundsInRoot.width)
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithTag("overview").assertExists()
            onAllNodesWithTag("home").assertCountEquals(0)
        }

    @Test
    fun settingsListOnABookTooNarrowForTwoPanesStaysOffTheHinge() =
        runDesktopComposeUiTest(width = 800, height = 900) {
            val hinge = FoldableHingeBounds(500.dp, 0.dp, 520.dp, 900.dp, 20.dp, 900.dp)
            val book =
                FoldableSplitLayout.Vertical(
                    FoldablePaneBounds(0.dp, 0.dp, 500.dp, 900.dp, 500.dp, 900.dp),
                    FoldablePaneBounds(520.dp, 0.dp, 800.dp, 900.dp, 280.dp, 900.dp),
                    hinge,
                )
            setContent {
                LogDateTheme {
                    NavDisplay(
                        backStack = listOf(HomeRoute, SettingsRoute()),
                        onBack = {},
                        sceneStrategies =
                            listOf(SettingsActivitySceneStrategy<NavKey>(supportsDualPane = { false }, foldableSplitLayout = { book })),
                        entryProvider =
                            entryProvider {
                                taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
                                taggedEntry<SettingsRoute>(
                                    ActivityPresentation.SettingsRoot.asMetadata() +
                                        (
                                            SETTINGS_CATEGORIES_METADATA_KEY to
                                                SettingsActivityCategories { Box(Modifier.fillMaxSize().testTag("categories")) }
                                        ),
                                ) {
                                    Box(Modifier.fillMaxSize().testTag("overview"))
                                }
                            },
                    )
                }
            }

            val list = onNodeWithTag("categories").fetchSemanticsNode().boundsInRoot
            assertTrue(list.right <= hinge.left.value, "the list ends before the hinge, at ${list.right}")
            onAllNodesWithTag("overview").assertCountEquals(0)
        }

    @Test
    fun aSettingsPageSceneHoldsOnlyThePageItDraws() {
        val home = NavEntry<NavKey>(HomeRoute) {}
        val root = NavEntry<NavKey>(SettingsRoute(), metadata = ActivityPresentation.SettingsRoot.asMetadata()) {}
        val page = NavEntry<NavKey>(AccountSettingsRoute, metadata = detailMetadata()) {}
        listOf(true, false).forEach { twoPanes ->
            val scene =
                with(SettingsActivitySceneStrategy<NavKey>({ twoPanes })) {
                    SceneStrategyScope<NavKey>().calculateScene(listOf(home, root, page))
                }
            // The list comes from the page's metadata, so a scene that also claimed the root could
            // keep it from the single-pane scene after the window shrinks.
            assertEquals(listOf(page), scene?.entries, "two panes: $twoPanes")
        }
    }

    @Test
    fun dualPaneCategoryRootSuppressesDetailBackArrowWhileNestedDetailKeepsIt() {
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                LogDateTheme {
                    NavDisplay(
                        backStack = listOf(HomeRoute, SettingsRoute(), PrivacySettingsRoute),
                        onBack = {},
                        sceneStrategies = listOf(SettingsActivitySceneStrategy<NavKey>({ true })),
                        entryProvider =
                            entryProvider {
                                taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
                                taggedEntry<SettingsRoute>(ActivityPresentation.SettingsRoot.asMetadata()) {
                                    Box(Modifier.testTag("overview"))
                                }
                                taggedEntry<PrivacySettingsRoute>(detailMetadata("privacy", isCategoryRoot = true)) {
                                    PrivacySettingsContent(
                                        onBack = {},
                                        onSetBiometricsEnabled = {},
                                        isBiometricsEnabled = true,
                                    )
                                }
                            },
                    )
                }
            }
            onAllNodesWithContentDescription("Back").assertCountEquals(0)
        }
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                LogDateTheme {
                    NavDisplay(
                        backStack = listOf(HomeRoute, SettingsRoute(), PrivacySettingsRoute),
                        onBack = {},
                        sceneStrategies = listOf(SettingsActivitySceneStrategy<NavKey>({ true })),
                        entryProvider =
                            entryProvider {
                                taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
                                taggedEntry<SettingsRoute>(ActivityPresentation.SettingsRoot.asMetadata()) {
                                    Box(Modifier.testTag("overview"))
                                }
                                taggedEntry<PrivacySettingsRoute>(detailMetadata("privacy", isCategoryRoot = false)) {
                                    PrivacySettingsContent(
                                        onBack = {},
                                        onSetBiometricsEnabled = {},
                                        isBiometricsEnabled = true,
                                    )
                                }
                            },
                    )
                }
            }
            onAllNodesWithContentDescription("Back").assertCountEquals(1)
        }
    }

    private fun verifyLayout(
        width: Int,
        directLink: Boolean,
    ) = runDesktopComposeUiTest(width = width, height = 800) {
        val stack = if (directLink) listOf(AccountSettingsRoute) else listOf(HomeRoute, SettingsRoute(), AccountSettingsRoute)
        setContent {
            LogDateTheme {
                NavDisplay(
                    backStack = stack,
                    onBack = {},
                    sceneStrategies = listOf(SettingsActivitySceneStrategy<NavKey>({ true })),
                    entryProvider =
                        entryProvider {
                            taggedEntry<HomeRoute> { Box(Modifier.testTag("home")) }
                            taggedEntry<SettingsRoute>(ActivityPresentation.SettingsRoot.asMetadata()) {
                                Box(Modifier.testTag("overview"))
                            }
                            taggedEntry<AccountSettingsRoute>(detailMetadata()) {
                                Box(Modifier.fillMaxSize().testTag("detail"))
                            }
                        },
                )
            }
        }
        onNodeWithTag("categories").assertExists()
        onAllNodesWithTag("home").assertCountEquals(0)
        onAllNodesWithTag("overview").assertCountEquals(0)
        val categories = onNodeWithTag("categories").fetchSemanticsNode().boundsInRoot
        val detail = onNodeWithTag("detail").fetchSemanticsNode().boundsInRoot
        assertTrue(categories.right <= detail.left)
        assertTrue(detail.width >= 400f)
    }

    private fun detailMetadata(
        selectedSection: String = "account",
        isCategoryRoot: Boolean = false,
    ): Map<String, Any> =
        ActivityPresentation.SettingsDetail(selectedSection).asMetadata() +
            (SETTINGS_CATEGORY_ROOT_METADATA_KEY to isCategoryRoot) +
            (
                SETTINGS_CATEGORIES_METADATA_KEY to
                    SettingsActivityCategories { section ->
                        assertEquals(selectedSection, section)
                        Box(Modifier.fillMaxSize().testTag("categories"))
                    }
            )
}
