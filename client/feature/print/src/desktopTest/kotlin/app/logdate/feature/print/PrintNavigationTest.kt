package app.logdate.feature.print

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.di.printFeatureModule
import app.logdate.feature.print.navigation.PostcardMailRoute
import app.logdate.feature.print.navigation.PrintOrdersRoute
import app.logdate.feature.print.navigation.printEntries
import app.logdate.feature.print.order.FakeOrderStore
import app.logdate.feature.print.order.PretendOrderStore
import app.logdate.feature.print.photos.CardPhotos
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.koin.compose.KoinApplication
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals

/** The routes open their screens with everything the app's own wiring gives them. */
@OptIn(ExperimentalTestApi::class)
class PrintNavigationTest {
    private val backStack = mutableStateListOf<NavKey>()
    private val outside =
        module {
            single<PretendOrderStore> { FakeOrderStore() }
            single<CardPhotos> { CardPhotos { _, _ -> emptyList() } }
        }

    @Test
    fun aPhotoOpensAsACard() = open(PostcardMailRoute("missing-photo", LocalDate(2026, 12, 14)), expecting = "Front")

    @Test
    fun ordersOpen() = open(PrintOrdersRoute, expecting = "Orders")

    @Test
    fun aRouteKeepsTheCardItSendsAgain() {
        val route = PostcardMailRoute("photo", card = PostcardDraft("photo", message = "Wish you were here"))
        assertEquals(route, Json.decodeFromString(Json.encodeToString(route)))
    }

    private fun open(
        route: NavKey,
        expecting: String,
    ) = runDesktopComposeUiTest(width = 411, height = 891) {
        val entries = entryProvider<NavKey> { printEntries(onBack = {}, onOrderAgain = { backStack.add(it) }) }
        setContent {
            KoinApplication(koinConfiguration { modules(printFeatureModule, outside) }) {
                LogDateTheme(dynamicColor = false) { entries(route).Content() }
            }
        }
        waitForIdle()
        onNodeWithText(expecting).assertExists()
    }
}
