package app.logdate.feature.postcards

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.ui.foldable.FoldablePosture
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Follows everything in the editor frame by frame as tools and screens open and close. Nothing may cover most of its way
 * in one frame, and nothing may be cut off on its way.
 */
@OptIn(ExperimentalTestApi::class)
class EditorMotionTest {
    @Test fun phone() = movesSmoothly(400, 860, tools + screens)

    @Test fun landscapePhone() = movesSmoothly(800, 360, tools)

    @Test fun tablet() = movesSmoothly(1280, 800, listOf("Background", "Mix a color", "Done"))

    @Test fun foldedLikeABook() = movesSmoothly(840, 960, listOf("Text", "Done", "Share", "Back"), FoldablePosture.Book)

    /** The panel comes up out of the toolbar. Fading in where it ends would look like a second thing on top. */
    @Test
    fun theToolbarGrowsIntoTheSharePanel() =
        runDesktopComposeUiTest(width = 400, height = 860) {
            openEditor(400, 860, null)
            val caption = film("Share").mapNotNull { frame -> frame.values.find { it.name == "Caption" } }
            val way = caption.first().whole.top - caption.last().whole.top
            assertTrue(way > SMALL, "The caption moved $way")
        }

    private fun movesSmoothly(
        width: Int,
        height: Int,
        taps: List<String>,
        posture: FoldablePosture? = null,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        openEditor(width, height, posture)
        val problems =
            taps.flatMap { name ->
                val frames = film(name)
                // What leaves is gone before the end of its way, so there is nothing to compare its steps with.
                frames
                    .last()
                    .filterValues { it.isShown }
                    .keys
                    .flatMap { id ->
                        frames.mapNotNull { it[id] }.problems()
                    }.map { "$name: $it" }
            }
        assertEquals("", problems.distinct().joinToString("\n"), "Jumped or cut off")
    }

    /** Where everything is on each frame after tapping [name]. */
    private fun DesktopComposeUiTest.film(name: String): List<Map<Int, Seen>> {
        mainClock.autoAdvance = false
        val frames = mutableListOf(seen())
        tap(name)
        repeat(FRAMES) {
            mainClock.advanceTimeByFrame()
            waitForIdle()
            frames += seen()
        }
        mainClock.autoAdvance = true
        waitForIdle()
        return frames
    }

    private fun DesktopComposeUiTest.seen(): Map<Int, Seen> {
        val found = mutableMapOf<Int, Seen>()

        fun visit(node: SemanticsNode) {
            val name =
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            if (name != null && node.layoutInfo.isPlaced) {
                val at = node.positionInRoot
                found[node.id] = Seen(name, Rect(at.x, at.y, at.x + node.size.width, at.y + node.size.height), node.boundsInRoot)
            }
            node.children.forEach(::visit)
        }
        onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().take(1).forEach(::visit)
        return found
    }

    private fun DesktopComposeUiTest.tap(name: String) {
        val described = onAllNodesWithContentDescription(name)
        val found = if (described.fetchSemanticsNodes().isNotEmpty()) described else onAllNodesWithText(name)
        found.onFirst().performClick()
    }

    private class Seen(
        val name: String,
        val whole: Rect,
        val shown: Rect,
    ) {
        val isShown = !shown.isEmpty
        val cutOff = maxOf(whole.width - shown.width, whole.height - shown.height)
    }

    private fun List<Seen>.problems(): List<String> {
        fun jump(
            direction: String,
            place: (Rect) -> Float,
        ): String? {
            val places = map { place(it.whole) }
            val steps = zipWithNext { a, b -> if (a.isShown && b.isShown) abs(place(b.whole) - place(a.whole)) else 0f }
            val most = steps.maxOrNull() ?: 0f
            val way = places.max() - places.min()
            return "${first().name} jumps ${most.toInt()} of ${way.toInt()} $direction".takeIf { most > SMALL && most > way * MOST_AT_ONCE }
        }

        // The small slides move over everything else between two screens, where nothing cuts them off.
        val atRest = maxOf(first().cutOff, last().cutOff)
        val most = maxOf { if (it.isShown) it.cutOff else 0f }
        val cut = "${first().name} is cut off by ${most.toInt()}".takeIf { most > atRest + SMALL && !first().name.startsWith("Slide ") }
        return listOfNotNull(jump("across", Rect::left), jump("down", Rect::top), cut)
    }

    private companion object {
        const val FRAMES = 30

        /** In pixels: a step no one can tell from the start of a movement. */
        const val SMALL = 16f
        const val MOST_AT_ONCE = 0.75f

        val tools =
            listOf("Add", "Close", "Text", "Done", "Slides", "Move right", "Done", "Background", "Mix a color", "Done") +
                listOf("Change format and size", "Custom", "Done", "Undo")
        val screens = listOf("Preview", "Close", "Share", "Slides together", "Back")
    }
}
