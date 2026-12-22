package app.logdate.feature.library.ui.add

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.domain.media.AddMediaOutcome
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.client.domain.media.AddMediaResult
import app.logdate.client.domain.media.AddedMedia
import app.logdate.client.media.MediaKind
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.LibraryScreenContent
import app.logdate.feature.library.ui.LibraryUiState
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What the Library says and shows while files are dropped on it and added. */
@OptIn(ExperimentalTestApi::class)
class LibraryAddingTest {
    private var items by mutableStateOf(List(27) { photo(day = 28 - it) })
    private var itemToShow by mutableStateOf<Uuid?>(null)
    private var progress by mutableStateOf<AddMediaProgress?>(null)
    private var outcome by mutableStateOf<AddMediaOutcome?>(null)
    private val dropIsOver = mutableStateOf(false)
    private val undone = mutableListOf<AddMediaResult>()
    private val shown = mutableListOf<Uuid>()

    @Test
    fun `it says what letting go does and then counts the files`() =
        library {
            dropIsOver.value = true
            waitForIdle()
            onNodeWithText("Copy to LogDate").assertIsDisplayed()

            dropIsOver.value = false
            progress = AddMediaProgress(2, 12)
            waitForIdle()
            onNodeWithText("Copy to LogDate").assertDoesNotExist()
            onNodeWithText("Copying 2 of 12").assertIsDisplayed()
        }

    @Test
    fun `it names the month and undoes`() =
        library {
            val result = AddMediaResult(added = listOf(added("2026-07-04"), added("2026-07-09")))
            say(result)
            onNodeWithText("2 photos saved to July 2026").assertIsDisplayed()
            onNodeWithText("Undo").performClick()
            waitForIdle()
            assertEquals(listOf(result), undone)
        }

    @Test
    fun `different months are not named`() =
        library {
            say(AddMediaResult(added = listOf(added("2026-07-04"), added("2025-01-09", MediaKind.Video))))
            onNodeWithText("2 items saved").assertIsDisplayed()
        }

    @Test
    fun `a file left out takes the month's place`() =
        library {
            say(AddMediaResult(added = listOf(added("2026-07-04"), added("2026-07-09")), unsupported = 1))
            onNodeWithText("2 photos saved. 1 file not supported").assertIsDisplayed()
        }

    @Test
    fun `a photo that is here already can be shown`() =
        library {
            val note = Uuid.random()
            say(AddMediaResult(existing = listOf(note)))
            onNodeWithText("Already saved").assertIsDisplayed()
            onNodeWithText("Show").performClick()
            waitForIdle()
            assertEquals(listOf(note), shown)
        }

    @Test
    fun `files that can't be read say what to do`() =
        library {
            say(AddMediaResult(unreadable = 2))
            onNodeWithText("2 files need downloading first").assertIsDisplayed()
            onNodeWithText("Undo").assertDoesNotExist()
        }

    @Test
    fun `the grid goes to an added photo once it arrives`() =
        library {
            val note = Uuid.random()
            itemToShow = note
            waitForIdle()
            onNodeWithContentDescription("December 28, 2026", substring = true).assertIsDisplayed()

            items = items + photo(day = 1).copy(noteIds = listOf(note))
            waitForIdle()
            onNodeWithContentDescription("December 1, 2026", substring = true).assertIsDisplayed()
            assertEquals(null, itemToShow)
        }

    private fun ComposeUiTest.say(result: AddMediaResult) {
        outcome = AddMediaOutcome.Finished(result)
        waitForIdle()
    }

    private fun added(
        day: String,
        kind: MediaKind = MediaKind.Photo,
    ) = AddedMedia(Uuid.random(), "logdate-media:$day", kind, Instant.parse("${day}T12:00:00Z"))

    private fun photo(day: Int) =
        LibraryMediaItem(
            uid = Uuid.random(),
            uri = "file:///photo-$day.jpg",
            isVideo = false,
            timestamp = Instant.parse("2026-12-${day.toString().padStart(2, '0')}T12:00:00Z"),
            shape = 1f,
        )

    private fun library(test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 411, height = 600) {
            val messages = SnackbarHostState()
            setContent {
                LogDateTheme {
                    LibraryScreenContent(
                        state = LibraryUiState.Content(listOf(LibraryGridGroup(YearMonth(2026, 12), items)), items.size),
                        onItemClick = {},
                        itemToShow = itemToShow,
                        onItemShown = { itemToShow = null },
                        addProgress = progress,
                        messages = messages,
                        dropIsOver = dropIsOver,
                    )
                    LibraryAddOutcomes(outcome, messages, undone::add, shown::add) { outcome = null }
                }
            }
            waitForIdle()
            test()
        }
}
