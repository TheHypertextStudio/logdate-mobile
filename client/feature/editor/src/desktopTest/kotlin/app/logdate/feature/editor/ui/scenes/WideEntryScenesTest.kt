package app.logdate.feature.editor.ui.scenes

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.journals.JournalNote
import app.logdate.feature.editor.ui.EntryEditorContent
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.editor.fakes.FakeJournalNotesRepository
import app.logdate.feature.editor.ui.handwriting.samplePhotoUri
import app.logdate.shared.model.PhotoPresentation
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.jetbrains.skia.Image
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** Renders the production editor with a day already in it, at every device shape, and checks that wide pages keep it beside the entry. */
@OptIn(ExperimentalTestApi::class)
@RunWith(Parameterized::class)
class WideEntryScenesTest(
    private val show: String,
    private val device: String,
    private val width: Int,
    private val height: Int,
    private val posture: String,
) {
    @Test
    fun capture() =
        runDesktopComposeUiTest(width = width, height = height) {
            val scope = MainScope()
            val notes = FakeJournalNotesRepository()
            val now = Clock.System.now()
            notes.seedExternally(
                JournalNote.Text(
                    creationTimestamp = now - 2.minutes,
                    lastUpdated = now,
                    content = EARLIER_WORDS,
                ),
            )
            notes.seedExternally(
                JournalNote.Image(
                    creationTimestamp = now - 1.minutes,
                    lastUpdated = now,
                    mediaRef = samplePhotoUri(),
                    caption = "The start of the trail",
                ),
            )
            val vm = productionEditorViewModel(scope, notes)
            setContent {
                provideFoldableLayoutInfo(layoutInfo()) {
                    LogDateTheme(darkTheme = false, dynamicColor = false) {
                        EntryEditorContent(onNavigateBack = {}, onEntrySaved = {}, viewModel = vm, handwritingEnabled = true)
                    }
                }
            }
            waitForIdle()
            val text = vm.createNewBlock(BlockType.TEXT) as TextBlockUiState
            vm.updateBlock(text.copy(content = "Halfway up he sat down and that was it. I carried him the rest of the way in the blanket."))
            if (show != "words") {
                val image = vm.createNewBlock(BlockType.IMAGE) as ImageBlockUiState
                vm.updateBlock(image.copy(uri = samplePhotoUri(), presentation = PhotoPresentation.Framed))
            }
            vm.setExpandedBlockId(if (show == "overview") null else text.id)
            waitForIdle()
            Thread.sleep(1200)
            waitForIdle()
            File("build/reports/wide-entry/$show-$device.png").apply {
                parentFile.mkdirs()
                writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
            }
            // Beside a photo, the words already have something to sit next to.
            if (columns && show != "write") {
                // The page stays composed but unplaced behind the words being written, so only placed text counts.
                val earlier = onAllNodesWithText(EARLIER_WORDS).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }.boundsInRoot
                val words = onNodeWithText("Halfway up he sat down", substring = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(earlier.right <= words.left, "Earlier today is not beside the entry: $earlier, $words")
            }
            scope.cancel()
        }

    private val columns = posture == "book" || (posture == "flat" && width >= 840)

    private fun layoutInfo(): FoldableLayoutInfo {
        if (posture == "flat") return FoldableLayoutInfo()
        val vertical = posture == "book"
        val x = if (vertical) width / 2 else 0
        val y = if (vertical) 0 else height / 2
        val right = if (vertical) x else width
        val bottom = if (vertical) height else y
        return FoldableLayoutInfo(
            isFoldable = true,
            posture = if (vertical) FoldablePosture.Book else FoldablePosture.Tabletop,
            hinge =
                FoldableHingeInfo(
                    orientation = if (vertical) FoldableHingeOrientation.Vertical else FoldableHingeOrientation.Horizontal,
                    state = FoldableHingeState.HalfOpened,
                    occlusionType = FoldableOcclusionType.None,
                    bounds = FoldableHingeBounds(x.dp, y.dp, right.dp, bottom.dp, (right - x).dp, (bottom - y).dp),
                    isSeparating = true,
                ),
        )
    }

    companion object {
        private const val EARLIER_WORDS = "Coffee on Elm Street. We sat there for an hour deciding whether to go at all."
        private val devices =
            listOf(
                arrayOf<Any>("phone", 412, 915, "flat"),
                arrayOf<Any>("open", 884, 1000, "flat"),
                arrayOf<Any>("book", 884, 760, "book"),
                arrayOf<Any>("halffold", 760, 884, "tabletop"),
                arrayOf<Any>("tablet", 1280, 800, "flat"),
                arrayOf<Any>("desktop", 1440, 900, "flat"),
            )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}-{1}")
        fun variants(): List<Array<Any>> =
            listOf("overview", "words", "write").flatMap { scene ->
                devices.map { arrayOf<Any>(scene, *it) }
            }
    }
}
