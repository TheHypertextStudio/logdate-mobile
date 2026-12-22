package app.logdate.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AccessibleControlsTest {
    @Test fun aCheckboxIsNamedByItsTextAndTheTextTogglesIt() =
        runDesktopComposeUiTest {
            val changes = mutableListOf<Boolean>()
            setContent { LogDateTheme { LabeledCheckbox(checked = false, onCheckedChange = changes::add) { Text("Erase this phone") } } }

            onNodeWithText("Erase this phone")
                .assertIsOff()
                .assertRole(Role.Checkbox)
                .assertHeightIsAtLeast(48.dp)
                .performClick()

            assertEquals(listOf(true), changes)
        }

    @Test fun calendarCellsSayTheirWholeDate() =
        runDesktopComposeUiTest {
            setContent {
                LogDateTheme {
                    Text(
                        "27",
                        Modifier.calendarDay(
                            LocalDate(2026, 11, 27),
                            selected = true,
                            onClick = {},
                            today = LocalDate(2026, 12, 22),
                            detail = "2 events",
                        ),
                    )
                }
            }

            onNodeWithContentDescription("November 27", substring = true).assertIsSelected().assertRole(Role.Button)
            onNodeWithContentDescription("2 events", substring = true).assertExists()
        }

    @Test fun longPressIsOfferedByName() =
        runDesktopComposeUiTest {
            setContent {
                Text("Day", Modifier.size(80.dp).clickableButton(onLongClickLabel = "Show actions", onLongClick = {}, onClick = {}))
            }

            onNodeWithText("Day")
                .assertRole(Role.Button)
                .assert(SemanticsMatcher("names its long press") { it.config[SemanticsActions.OnLongClick].label == "Show actions" })
        }

    @Test fun headingsAreHeadings() =
        runDesktopComposeUiTest {
            setContent { Text("Places", Modifier.headingText()) }
            onNodeWithText("Places").assert(isHeading())
        }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertRole(role: Role) =
        assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, role))
}
