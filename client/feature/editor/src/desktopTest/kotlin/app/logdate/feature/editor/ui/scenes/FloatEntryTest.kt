package app.logdate.feature.editor.ui.scenes

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.feature.editor.navigation.EditorLaunchMode
import app.logdate.feature.editor.navigation.EntryFloater
import app.logdate.feature.editor.navigation.LocalEntryFloater
import app.logdate.feature.editor.ui.EntryEditorContent
import app.logdate.feature.editor.ui.editor.BlockType
import app.logdate.feature.editor.ui.editor.DraftState
import app.logdate.feature.editor.ui.editor.TextBlockUiState
import app.logdate.ui.theme.LogDateTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import org.jetbrains.skia.Image
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class FloatEntryTest {
    private class RecordingFloater : EntryFloater {
        val floats = mutableListOf<Uuid?>()
        override val floated = MutableSharedFlow<Uuid>(extraBufferCapacity = 1)

        override fun float(
            draftId: Uuid?,
            launchMode: EditorLaunchMode,
        ): Boolean {
            floats += draftId
            draftId?.let(floated::tryEmit)
            return true
        }
    }

    @Test
    fun `Float saves the entry as a draft, hands that draft to the floating window and leaves`() =
        runDesktopComposeUiTest(width = 412, height = 900) {
            val scope = MainScope()
            val vm = productionEditorViewModel(scope)
            val floater = RecordingFloater()
            var timesLeft = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalEntryFloater provides floater) {
                        EntryEditorContent(onNavigateBack = { timesLeft++ }, onEntrySaved = {}, viewModel = vm)
                    }
                }
            }
            waitForIdle()
            val text = vm.createNewBlock(BlockType.TEXT) as TextBlockUiState
            vm.updateBlock(text.copy(content = "Coffee by the window"))
            vm.setExpandedBlockId(null)
            waitForIdle()

            onNodeWithContentDescription("Entry options").performClick()
            waitForIdle()
            // For review sheets: the entry options with Float.
            onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { layer ->
                File("build/reports/first-entry/float-menu-$layer.png").apply {
                    parentFile.mkdirs()
                    writeBytes(
                        Image
                            .makeFromBitmap(onAllNodes(isRoot())[layer].captureToImage().asSkiaBitmap())
                            .encodeToData()!!
                            .bytes,
                    )
                }
            }
            onNodeWithTag("entry_float").performClick()
            waitUntil(timeoutMillis = 5_000) { timesLeft > 0 }

            val floated = assertNotNull(floater.floats.single(), "The entry floated without its draft")
            assertEquals((vm.editorState.value.draftState as DraftState.Active).id, floated)
            waitForIdle()
            assertEquals(1, timesLeft, "Floating an entry must leave its page once, or the page beneath closes too")
            scope.cancel()
        }

    @Test
    fun `an entry moved into a floating window from elsewhere leaves this window`() =
        runDesktopComposeUiTest(width = 412, height = 900) {
            val scope = MainScope()
            val vm = productionEditorViewModel(scope)
            val floater = RecordingFloater()
            var left = false
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalEntryFloater provides floater) {
                        EntryEditorContent(onNavigateBack = { left = true }, onEntrySaved = {}, viewModel = vm)
                    }
                }
            }
            waitForIdle()
            val text = vm.createNewBlock(BlockType.TEXT) as TextBlockUiState
            vm.updateBlock(text.copy(content = "Coffee by the window"))
            waitUntil(timeoutMillis = 5_000) { vm.editorState.value.draftState is DraftState.Active }
            val draft = (vm.editorState.value.draftState as DraftState.Active).id

            floater.floated.tryEmit(Uuid.random())
            waitForIdle()
            assertTrue(!left, "Another entry floating must not close this one")

            floater.floated.tryEmit(draft)
            waitUntil(timeoutMillis = 5_000) { left }
            scope.cancel()
        }
}
