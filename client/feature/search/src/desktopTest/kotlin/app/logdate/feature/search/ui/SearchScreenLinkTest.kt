package app.logdate.feature.search.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** A link or a recent search fills the field and searches, with the real view model behind the screen. */
@OptIn(ExperimentalTestApi::class)
class SearchScreenLinkTest {
    @Test
    fun `a link with words shows them in the field and searches them`() =
        runComposeUiTest {
            val viewModel = searchViewModelWithoutResults()
            show(viewModel, initialQuery = "milo")

            waitUntil(timeoutMillis = 5_000) { viewModel.searchState.value == SearchScreenState.Empty("milo") }
            assertEquals("milo", shownQuery())
        }

    @Test
    fun `a recent search fills the field and searches again`() =
        runComposeUiTest {
            val viewModel = searchViewModelWithoutResults(recentSearches = listOf("lake days"))
            show(viewModel)

            onNodeWithText("lake days").performClick()

            waitUntil(timeoutMillis = 5_000) { viewModel.searchState.value == SearchScreenState.Empty("lake days") }
            assertEquals("lake days", shownQuery())
        }

    private fun ComposeUiTest.show(
        viewModel: SearchViewModel,
        initialQuery: String = "",
    ) = setContent {
        LogDateTheme {
            SearchScreen(
                onResultClick = {},
                onResultOpenDay = {},
                onGoBack = {},
                initialQuery = initialQuery,
                viewModel = viewModel,
            )
        }
    }

    private fun ComposeUiTest.shownQuery(): String =
        onNodeWithTag(SEARCH_SCREEN_INPUT_ACCESSIBILITY_TAG)
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText]
            .text
}
