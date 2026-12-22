package app.logdate.feature.editor.ui.frames

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.repository.journals.JournalNote
import app.logdate.feature.editor.ui.EntryEditorContent
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.fakes.FakeJournalNotesRepository
import app.logdate.feature.editor.ui.scenes.productionEditorViewModel
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** Today's notes can load after a tablet's editor opens. The entry must glide aside for them, never jump. */
@OptIn(ExperimentalTestApi::class)
class EarlierTodayArrivalFramesTest {
    @Test
    fun wordsBeingWrittenGlideAside() = entryGlidesAside(writing = true)

    @Test
    fun entryOnThePageGlidesAside() = entryGlidesAside(writing = false)

    private fun entryGlidesAside(writing: Boolean) =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val scope = MainScope()
            val notes = FakeJournalNotesRepository()
            val vm = productionEditorViewModel(scope, notes)
            setContent {
                LogDateTheme(darkTheme = false, dynamicColor = false) {
                    EntryEditorContent(onNavigateBack = {}, onEntrySaved = {}, viewModel = vm, handwritingEnabled = true)
                }
            }
            waitForIdle()
            val text = vm.createNewBlock(BlockType.TEXT) as TextBlockUiState
            vm.updateBlock(text.copy(content = WORDS))
            vm.setExpandedBlockId(if (writing) text.id else null)
            waitForIdle()

            fun left() =
                onAllNodesWithText(WORDS)
                    .fetchSemanticsNodes()
                    .single { it.layoutInfo.isPlaced }
                    .positionInRoot.x
            mainClock.autoAdvance = false
            val lefts = mutableListOf(left())
            val now = Clock.System.now()
            notes.seedExternally(
                JournalNote.Text(creationTimestamp = now - 1.minutes, lastUpdated = now, content = "Coffee on Elm Street."),
            )
            repeat(FRAMES) {
                mainClock.advanceTimeByFrame()
                waitForIdle()
                lefts += left()
            }
            mainClock.autoAdvance = true
            scope.cancel()

            val total = abs(lefts.last() - lefts.first())
            assertTrue(total > 100f, "The entry never moved aside: $lefts")
            val largest = lefts.zipWithNext { a, b -> abs(b - a) }.max()
            assertTrue(largest < total * MAX_SINGLE_FRAME_SHARE, "One frame carries $largest of $total: $lefts")
        }

    private companion object {
        const val WORDS = "Halfway up he sat down"
        const val FRAMES = 40
        const val MAX_SINGLE_FRAME_SHARE = 0.4f
    }
}
