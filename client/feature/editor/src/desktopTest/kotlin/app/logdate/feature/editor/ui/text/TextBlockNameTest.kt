package app.logdate.feature.editor.ui.text

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class TextBlockNameTest {
    @Test
    fun `the writing field is one named control before and after writing`() =
        runDesktopComposeUiTest {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    TextBlockContent(TextBlockUiState(), onTextChanged = {}, onFocused = {})
                }
            }
            val field = onNodeWithTag(LOGDATE_EDITOR_TEXT_INPUT_TAG)
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).assertCountEquals(1)
            field.assertTextContains("What's on your mind?")

            field.performTextInput("Lunch with Sam")

            field.assertTextEquals("Lunch with Sam")
            field.assertContentDescriptionContains("What's on your mind?")
        }
}
