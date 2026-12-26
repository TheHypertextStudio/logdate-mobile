package app.logdate.feature.journals.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.feature.journals.ui.detail.JournalDetailScreenContent
import app.logdate.feature.journals.ui.detail.JournalDetailUiState
import app.logdate.feature.journals.ui.picker.JournalContentPickerDateGroup
import app.logdate.feature.journals.ui.picker.JournalContentPickerItem
import app.logdate.feature.journals.ui.picker.JournalContentPickerItemKind
import app.logdate.feature.journals.ui.picker.JournalContentPickerScreenContent
import app.logdate.feature.journals.ui.picker.JournalContentPickerUiState
import app.logdate.feature.journals.ui.picker.contentPickerGridColumnCount
import app.logdate.ui.adaptive.ActivityRouteFrame
import app.logdate.ui.theme.LogDateTheme
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class JournalContentPickerScreenTest {
    @Test
    fun `nonvisual cards prioritize their content over type labels`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val recording =
                JournalContentPickerItem(
                    id = Uuid.random(),
                    kind = JournalContentPickerItemKind.RECORDING,
                    timestamp = Instant.parse("2026-10-06T08:00:00Z"),
                    title = "Rain against the glass",
                )
            val photo =
                JournalContentPickerItem(
                    id = Uuid.random(),
                    kind = JournalContentPickerItemKind.PHOTO,
                    timestamp = Instant.parse("2026-10-06T07:00:00Z"),
                    title = "Rain on the windowsill",
                )
            setContent {
                LogDateTheme {
                    JournalContentPickerScreenContent(
                        state =
                            JournalContentPickerUiState(
                                groups =
                                    listOf(
                                        JournalContentPickerDateGroup(
                                            LocalDate(2026, 10, 6),
                                            items = listOf(sampleWriting, recording, photo),
                                        ),
                                    ),
                            ),
                    )
                }
            }

            onNodeWithText(checkNotNull(sampleWriting.title)).assertIsDisplayed()
            onNodeWithText(checkNotNull(recording.title)).assertIsDisplayed()
            onNodeWithText(checkNotNull(photo.title)).assertIsDisplayed()
            onNodeWithText("Writing").assertDoesNotExist()
            onNodeWithText("Recording").assertDoesNotExist()
            onNodeWithText("Photo").assertDoesNotExist()
        }

    @Test
    fun `photos come before what else is from the day and everything can be picked`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val writing = item(JournalContentPickerItemKind.WRITING, "Found the trail by accident")
            val photo = item(JournalContentPickerItemKind.PHOTO, "Lake", mediaRef = "file:///lake.jpg")
            val photoWithoutFile = item(JournalContentPickerItemKind.PHOTO, "Missing")
            val toggled = mutableListOf<Uuid>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    JournalContentPickerScreenContent(
                        state =
                            JournalContentPickerUiState(
                                journalTitle = "Weekends",
                                groups =
                                    listOf(JournalContentPickerDateGroup(LocalDate(2025, 7, 19), listOf(writing, photo, photoWithoutFile))),
                                selectedItems = listOf(writing),
                            ),
                        onToggleSelection = { toggled += it },
                    )
                }
            }

            fun node(name: String) = onNode(isToggleable() and hasContentDescription(name, substring = true))
            node("Found the trail").assertIsOn()
            assertTrue(
                node("Lake").fetchSemanticsNode().boundsInRoot.bottom <= node("Found the trail").fetchSemanticsNode().boundsInRoot.top,
            )

            node("Lake").performClick()
            node("Missing").performClick()
            runOnIdle { assertEquals(listOf(photo.id, photoWithoutFile.id), toggled) }
        }

    @Test
    fun `chosen entries keep their titles at the largest text`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val title = "Coffee with Maya"
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    LogDateTheme {
                        JournalContentPickerScreenContent(
                            state = JournalContentPickerUiState(selectedItems = listOf(item(JournalContentPickerItemKind.WRITING, title))),
                        )
                    }
                }
            }
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(title, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(layouts.single().hasVisualOverflow)
        }

    @Test
    fun `picker keeps a readable number of masonry columns`() {
        assertEquals(1, contentPickerGridColumnCount(360.dp, fontScale = 1f))
        assertEquals(1, contentPickerGridColumnCount(411.dp, fontScale = 1f))
        assertEquals(2, contentPickerGridColumnCount(840.dp, fontScale = 1f))
        assertEquals(3, contentPickerGridColumnCount(1280.dp, fontScale = 1f))
        assertEquals(1, contentPickerGridColumnCount(411.dp, fontScale = 2f))
    }

    @Test
    fun `picker exposes its search field as a search control`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    ActivityRouteFrame {
                        JournalContentPickerScreenContent(
                            state = JournalContentPickerUiState(),
                        )
                    }
                }
            }

            onNodeWithTag("workspace_search").assertIsDisplayed()
            onAllNodes(hasSetTextAction()).assertCountEquals(1)
        }

    @Test
    fun `picker presents date headings in the user's locale`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val date = LocalDate(2026, 10, 6)
            setContent {
                LogDateTheme {
                    JournalContentPickerScreenContent(
                        state =
                            JournalContentPickerUiState(
                                groups = listOf(JournalContentPickerDateGroup(date, listOf(sampleWriting))),
                            ),
                    )
                }
            }

            onNodeWithText(formatDateLocalized(date)).assertIsDisplayed()
        }

    @Test
    fun `Add existing content opens the nested picker`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var openedPicker = false
            setContent {
                LogDateTheme {
                    JournalDetailScreenContent(
                        uiState =
                            JournalDetailUiState.Success(
                                journalId = Uuid.random(),
                                title = "October notes",
                                entries = emptyList(),
                            ),
                        onGoBack = {},
                        onOpenContentPicker = { openedPicker = true },
                    )
                }
            }

            onNodeWithContentDescription("Add to journal").performClick()
            onNodeWithText("Create entry").assertIsDisplayed()
            onNodeWithText("Add existing content").performClick()

            assertTrue(openedPicker)
        }

    @Test
    fun `compact picker exposes selection and review removal semantics`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val writing =
                JournalContentPickerItem(
                    id = Uuid.random(),
                    kind = JournalContentPickerItemKind.WRITING,
                    timestamp = Instant.parse("2026-10-06T08:00:00Z"),
                    title = "Morning note",
                )
            var selectedItems by mutableStateOf(emptyList<JournalContentPickerItem>())
            setContent {
                LogDateTheme {
                    JournalContentPickerScreenContent(
                        state =
                            JournalContentPickerUiState(
                                journalTitle = "October notes",
                                groups =
                                    listOf(
                                        JournalContentPickerDateGroup(
                                            date = LocalDate(2026, 10, 6),
                                            items = listOf(writing),
                                        ),
                                    ),
                                selectedItems = selectedItems,
                            ),
                        onToggleSelection = { contentId ->
                            selectedItems =
                                if (contentId in selectedItems.map { it.id }) {
                                    selectedItems.filterNot { it.id == contentId }
                                } else {
                                    selectedItems + writing
                                }
                        },
                        onRemoveSelection = { contentId ->
                            selectedItems = selectedItems.filterNot { it.id == contentId }
                        },
                    )
                }
            }

            onNodeWithContentDescription("Writing: Morning note").assertIsOff().performClick()
            onNodeWithContentDescription("Writing: Morning note").assertIsOn()
            onNodeWithContentDescription("Remove Morning note from selection").performClick()

            onNodeWithContentDescription("Writing: Morning note").assertIsOff().assertIsDisplayed()
            onNodeWithContentDescription("Remove Morning note from selection").assertDoesNotExist()
        }

    private fun item(
        kind: JournalContentPickerItemKind,
        title: String,
        mediaRef: String? = null,
    ) = JournalContentPickerItem(Uuid.random(), kind, Instant.parse("2025-07-19T15:00:00Z"), title, mediaRef)
}

private val sampleWriting =
    JournalContentPickerItem(
        id = Uuid.random(),
        kind = JournalContentPickerItemKind.WRITING,
        timestamp = Instant.parse("2026-10-06T08:00:00Z"),
        title = "Morning note",
    )
