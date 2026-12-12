package app.logdate.feature.editor.ui.frames

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.datastore.EntryStartMode
import app.logdate.feature.editor.ui.MainEditorContent
import app.logdate.feature.editor.ui.editor.EditorState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.feature.editor.ui.handwriting.EntryPageChrome
import app.logdate.feature.editor.ui.handwriting.EntryPageOverview
import app.logdate.feature.editor.ui.handwriting.EntryPageOverviewState
import app.logdate.feature.editor.ui.state.BlocksUiState
import app.logdate.ui.theme.LogDateTheme
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertTrue

/**
 * Steps editor block transitions one frame at a time and fails when any single frame carries most of the change,
 * which is what a snap looks like. Set LOGDATE_FRAME_STRIPS=1 to also write every frame and a contact sheet to
 * build/frames for inspection.
 */
@OptIn(ExperimentalTestApi::class)
class EditorBlockTransitionFramesTest {
    private val out by lazy { File(System.getProperty("user.dir"), "build/frames").apply { mkdirs() } }

    private fun scenario(
        name: String,
        initial: EditorState,
        expanded: Boolean = false,
        tracked: String? = null,
        change: (EditorState) -> EditorState,
    ) = runDesktopComposeUiTest(width = 360, height = 640) {
        var editor by mutableStateOf(initial)
        var focus by mutableStateOf<Float?>(null)
        val page = EntryPageOverviewState(false)
        setContent {
            val current = editor
            val ui =
                BlocksUiState(
                    blocks = current.blocks,
                    expandedBlockId = current.expandedBlockId,
                    availableJournals = emptyList(),
                    selectedJournalIds = emptyList(),
                    onBlockFocused = {},
                    onJournalSelectionChanged = {},
                    onUpdateBlock = {},
                    onCreateBlock = { _, _ -> TextBlockUiState() },
                    onDeleteBlock = {},
                )
            LogDateTheme(dynamicColor = false) {
                EntryPageChrome(
                    current,
                    page,
                    EntryStartMode.TEXT,
                    {},
                    {},
                    {},
                    safeInsets = WindowInsets(0, 24, 0, 16),
                    focusProgress = focus,
                    header = {},
                ) {
                    MainEditorContent(
                        ui,
                        false,
                        {},
                        expandAnySelectedBlock = expanded,
                        floatingChrome = true,
                        onBlockFocusTransitionProgress = { focus = it },
                        overviewContent = { EntryPageOverview(it, emptyList(), page, EntryStartMode.TEXT) },
                    )
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false
        val frames = mutableListOf<BufferedImage>()
        val tops = mutableListOf<Float>()

        fun capture() {
            frames += onRoot().captureToImage().toAwtImage()
            tracked?.let { tops += onNodeWithText(it).getUnclippedBoundsInRoot().top.value }
        }
        capture()
        runOnIdle { editor = change(editor) }
        repeat(FRAMES) {
            mainClock.advanceTimeByFrame()
            capture()
        }
        mainClock.autoAdvance = true
        if (System.getenv("LOGDATE_FRAME_STRIPS") != null) writeStrip(name, frames)
        // Something that moves is judged by its position, since a moving edge changes many pixels on every frame;
        // something that appears or disappears is judged by how much of the picture changes per frame.
        val total =
            if (tracked !=
                null
            ) {
                abs(tops.last() - tops.first()).toDouble()
            } else {
                difference(frames.first(), frames.last())
            }
        assertTrue(total > 0.0, "$name: the change never reached the screen")
        val steps =
            if (tracked !=
                null
            ) {
                tops.zipWithNext { a, b -> abs(b - a).toDouble() }
            } else {
                frames.zipWithNext { a, b -> difference(a, b) }
            }
        val largest = steps.max()
        assertTrue(
            largest < total * MAX_SINGLE_FRAME_SHARE,
            "$name: frame ${steps.indexOf(largest) + 1} carries ${(largest / total * 100).roundToInt()}% of the change",
        )
    }

    /** Mean absolute per-channel difference between two frames, 0 to 255. */
    private fun difference(
        a: BufferedImage,
        b: BufferedImage,
    ): Double {
        var sum = 0L
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                val p = a.getRGB(x, y)
                val q = b.getRGB(x, y)
                sum += abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)) +
                    abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) +
                    abs((p and 0xFF) - (q and 0xFF))
            }
        }
        return sum.toDouble() / (a.width * a.height * 3)
    }

    private fun writeStrip(
        name: String,
        frames: List<BufferedImage>,
    ) {
        val w = frames.first().width / 2
        val h = frames.first().height / 2
        val columns = 8
        val rows = (frames.size + columns - 1) / columns
        val sheet = BufferedImage(w * columns, h * rows, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        frames.forEachIndexed { i, f ->
            g.drawImage(f, (i % columns) * w, (i / columns) * h, w, h, null)
            g.color = java.awt.Color.RED
            g.drawString("$i", (i % columns) * w + 4, (i / columns) * h + 14)
        }
        g.dispose()
        ImageIO.write(sheet, "png", File(out, "$name.png"))
        File(out, name).mkdirs()
        frames.forEachIndexed { i, f -> ImageIO.write(f, "png", File(out, "$name/%02d.png".format(i))) }
    }

    @Test
    fun addTextBlock() {
        val first = TextBlockUiState(content = "Morning walk by the river")
        scenario("add-text-block", EditorState(blocks = listOf(first)), tracked = "Add to entry") {
            it.copy(
                blocks =
                    it.blocks + TextBlockUiState(),
            )
        }
    }

    @Test
    fun removeEmptyBlock() {
        val first = TextBlockUiState(content = "Morning walk by the river")
        val empty = TextBlockUiState()
        val last = TextBlockUiState(content = "Coffee after")
        scenario("remove-empty-block", EditorState(blocks = listOf(first, empty, last)), tracked = "Coffee after") {
            it.copy(blocks = listOf(first, last))
        }
    }

    @Test
    fun backOnLoneEmptyFocusedBlock() {
        val empty = TextBlockUiState()
        scenario("back-lone-empty", EditorState(blocks = listOf(empty), expandedBlockId = empty.id), expanded = true) {
            it.copy(blocks = emptyList(), expandedBlockId = null)
        }
    }

    private companion object {
        const val FRAMES = 32

        /** On main, each of these transitions put 70-100% of its change on one frame. */
        const val MAX_SINGLE_FRAME_SHARE = 0.4
    }
}
