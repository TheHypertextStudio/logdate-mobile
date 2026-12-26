package app.logdate.feature.postcards

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.foldable.FoldablePosture
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every control of the editor, its tools, its preview and the share screen stays clear of the system bars, a camera and the keyboard. */
@OptIn(ExperimentalTestApi::class)
class EditorInsetsTest {
    @Test fun phone() = staysClear(411, 891)

    @Test fun smallPhoneWithButtonNavigation() = staysClear(360, 640, bars = SystemBars(top = 24.dp, bottom = 48.dp))

    @Test fun landscapePhoneWithTheCameraOnTheRight() = staysClear(800, 360, bars = SystemBars(24.dp, 24.dp, right = 48.dp))

    @Test fun landscapePhoneWithButtonNavigation() = staysClear(800, 360, bars = SystemBars(24.dp, left = 32.dp, right = 48.dp))

    @Test fun foldedLikeABook() = staysClear(840, 960, FoldablePosture.Book)

    @Test fun foldedLikeALaptop() = staysClear(840, 960, FoldablePosture.Tabletop)

    @Test fun tablet() = staysClear(1280, 800)

    private fun staysClear(
        width: Int,
        height: Int,
        posture: FoldablePosture? = null,
        bars: SystemBars = SystemBars.on(width, height),
    ) = runDesktopComposeUiTest(width = width, height = height, effectContext = withoutMotion) {
        var shown by mutableStateOf(bars)
        openEditor(width, height, posture) { shown }
        val outside = mutableListOf<String>()

        fun look(screen: String) {
            waitForIdle()
            val clear =
                Rect(shown.left.value, shown.top.value, width - shown.right.value, height - maxOf(shown.bottom, shown.keyboard).value)
            outside += controls().filterNot { (_, at) -> clear.contains(at) }.map { (name, at) -> "$screen: $name $at" }
        }

        look("Editor")
        listOf("Text", "Draw", "Slides", "Background", "Change format and size", "Add").forEach { tool ->
            // Wide windows always show what "Add" opens.
            if (!tap(tool)) return@forEach
            look(tool)
            shown = bars.copy(keyboard = 260.dp)
            if (tool == "Text") look("Text with the keyboard")
            shown = bars
            waitForIdle()
            if (!tap("Done")) tap("Close")
            waitForIdle()
        }
        tap("Preview")
        look("Preview")
        tap("Close")
        waitForIdle()
        tap("Share")
        look("Share")
        if (onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()) {
            onAllNodes(hasSetTextAction()).onFirst().performClick()
            shown = bars.copy(keyboard = 260.dp)
            waitForIdle()
            val caption = onAllNodes(hasSetTextAction()).fetchSemanticsNodes().first().boundsInRoot
            if (caption.bottom > height - 260 || caption.height < 32) outside += "Share with the keyboard: Caption $caption"
        }
        assertEquals("", outside.joinToString("\n"), "Under the system bars, the camera or the keyboard")
    }

    private fun DesktopComposeUiTest.tap(name: String): Boolean {
        val described = onAllNodesWithContentDescription(name)
        val written = onAllNodesWithText(name)
        val found = listOf(described, written).firstOrNull { it.fetchSemanticsNodes().isNotEmpty() } ?: return false
        found.onFirst().performClick()
        return true
    }

    /** What can be tapped or typed in, but not what lies on the canvas or in a row that runs to the window's edges. */
    private fun DesktopComposeUiTest.controls(): List<Pair<String, Rect>> {
        val found = mutableListOf<Pair<String, Rect>>()

        fun visit(node: SemanticsNode) {
            val config = node.config
            val name =
                config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            val isControl = SemanticsActions.OnClick in config || SemanticsActions.SetText in config
            if (isControl && name != null && ON_CANVAS.none { name.startsWith(it) } &&
                !node.boundsInRoot.isEmpty
            ) {
                found += name to node.boundsInRoot
            }
            node.children.forEach(::visit)
        }
        onAllNodes(isRoot()).fetchSemanticsNodes().forEach(::visit)
        return found
    }

    private fun Rect.contains(other: Rect) =
        other.left >= left - 1 && other.top >= top - 1 && other.right <= right + 1 && other.bottom <= bottom + 1

    private companion object {
        val ON_CANVAS = listOf("Slide ", "Add slide", "Photo, ")
    }
}
