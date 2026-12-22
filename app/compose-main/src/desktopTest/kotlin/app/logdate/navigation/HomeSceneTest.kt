@file:Suppress("ktlint:standard:function-naming")

package app.logdate.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.logdate.feature.core.main.HomeRoute
import app.logdate.feature.core.main.LocalHomeDetail
import app.logdate.feature.library.navigation.MediaDetailRoute
import app.logdate.feature.library.navigation.mediaDetailEntry
import app.logdate.ui.navigation.ActivityPresentation
import app.logdate.ui.navigation.asMetadata
import app.logdate.ui.navigation.taggedEntry
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.workspace.LocalWorkspacePane
import app.logdate.ui.workspace.WorkspaceDestination
import app.logdate.ui.workspace.WorkspaceListDetailLayout
import app.logdate.ui.workspace.WorkspacePane
import app.logdate.ui.workspace.WorkspaceScaffold
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** Opening an item from Home's Library, with the production route metadata. */
@OptIn(ExperimentalTestApi::class)
class HomeSceneTest {
    private val first = Uuid.random()
    private val second = Uuid.random()
    private val production = entryProvider<NavKey> { mediaDetailEntry(onBack = {}, onOpenDay = {}, onOpenJournal = {}) }
    private val stack = mutableStateListOf<NavKey>(HomeRoute)
    private var homesCreated = 0
    private var width by mutableStateOf(1280)
    private var pane: WorkspacePane? = null
    private var shownId: String? = null

    @Test
    fun anOpenItemSitsBesideTheListAndNavigationStays() =
        home {
            stack.add(MediaDetailRoute(first))
            waitForIdle()

            val list = onNodeWithTag("list").getBoundsInRoot()
            val item = onNodeWithTag("item").getBoundsInRoot()
            assertTrue(list.right <= item.left, "The list $list must end before the item $item")
            onNodeWithText("Library").assertIsDisplayed()
            assertEquals(WorkspacePane.Detail, pane)
            assertEquals(1, homesCreated, "Home must stay where it is when an item opens")

            stack.removeLast()
            waitForIdle()
            onAllNodesWithTag("item").assertCountEquals(0)
            assertEquals(1, homesCreated, "Home must stay where it is when an item closes")
        }

    @Test
    fun aClosingItemFadesInsteadOfVanishing() =
        home {
            stack.add(MediaDetailRoute(first))
            waitForIdle()
            val item = onNodeWithTag("item").getBoundsInRoot()
            val x = (item.left.value + item.right.value).toInt() / 2
            val y = (item.top.value + item.bottom.value).toInt() / 2

            mainClock.autoAdvance = false
            stack.removeLast()
            val greens =
                List(40) {
                    mainClock.advanceTimeByFrame()
                    val pixel = onRoot().captureToImage().toPixelMap()[x, y]
                    pixel.green - pixel.red
                }
            assertTrue(greens.zipWithNext().all { (before, after) -> before - after < 0.6f }, "It vanished on one frame: $greens")
            assertTrue(greens.last() < 0.05f, "It never left: $greens")
        }

    @Test
    fun aNarrowWindowGivesTheItemThePageAndWideningPutsItBesideTheList() =
        home {
            width = 411
            waitForIdle()
            stack.add(MediaDetailRoute(first))
            waitForIdle()
            onAllNodesWithTag("list").assertCountEquals(0)
            onNodeWithTag("item").assertIsDisplayed()
            assertEquals(WorkspacePane.Alone, pane)

            width = 1280
            waitForIdle()
            onNodeWithTag("list").assertIsDisplayed()
            onNodeWithTag("item").assertIsDisplayed()
        }

    @Test
    fun eachOpenedItemIsItsOwnNotTheOneOpenedBefore() =
        home {
            listOf(first, second).forEach { id ->
                stack.add(MediaDetailRoute(id))
                waitForIdle()
                assertEquals(id.toString(), shownId)
                stack.removeLast()
                waitForIdle()
            }
        }

    @Test
    fun fullScreenCoversHomeAndBackReturnsBothPanes() =
        home {
            stack.add(MediaDetailRoute(first))
            stack.add(MediaDetailRoute(second))
            waitForIdle()
            onAllNodesWithTag("list").assertCountEquals(0)

            stack.removeLast()
            waitForIdle()
            onNodeWithTag("list").assertIsDisplayed()
            onNodeWithTag("item").assertIsDisplayed()
        }

    private fun home(check: DesktopComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val owner =
                object : ViewModelStoreOwner {
                    override val viewModelStore = ViewModelStore()
                }
            setContent {
                LogDateTheme {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                        Box(Modifier.width(width.dp)) { Display() }
                    }
                }
            }
            waitForIdle()
            check()
        }

    @Composable
    private fun Display() {
        NavDisplay(
            backStack = stack,
            onBack = { stack.removeLastOrNull() },
            sceneStrategies = listOf(rememberHomeSceneStrategy(supportsDetail = width > 800)),
            entryDecorators =
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberPerVisitViewModelsDecorator(),
                    rememberWorkspaceRouteDecorator(),
                ),
            entryProvider =
                entryProvider {
                    taggedEntry<HomeRoute>(ActivityPresentation.Home.asMetadata()) { Home() }
                    taggedEntry<MediaDetailRoute>(metadata = { production(it).metadata }) { route ->
                        val model = viewModel { OpenItem(route.id) }
                        shownId = model.id
                        pane = LocalWorkspacePane.current
                        Box(Modifier.fillMaxSize().background(Color.Green).testTag("item"))
                    }
                },
        )
    }

    @Composable
    private fun Home() {
        remember { homesCreated++ }
        WorkspaceScaffold(
            listOf(WorkspaceDestination("library", "Library", Icons.Rounded.PhotoLibrary)),
            "library",
            {},
            onSearch = {},
        ) {
            WorkspaceListDetailLayout(detail = LocalHomeDetail.current) { Box(Modifier.fillMaxSize().testTag("list")) }
        }
    }

    private class OpenItem(
        val id: String,
    ) : ViewModel()
}
