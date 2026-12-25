package app.logdate.feature.postcards.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Keyboard control of the editor. Fields take their own keys first, so typing never triggers a shortcut.
 *
 * @param onEscape closes what is open, or null when nothing is
 */
internal fun CanvasEditorViewModel.onEditorKey(
    event: KeyEvent,
    state: CanvasEditorState,
    onEscape: (() -> Unit)?,
    onAdd: () -> Unit,
    onPreview: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.Escape) return onEscape?.invoke() != null
    if (state.textEditing != null) return false
    if (event.isCtrlPressed || event.isMetaPressed) {
        when (event.key) {
            Key.Z -> if (event.isShiftPressed) redo() else undo()
            Key.S -> saveNow()
            else -> return false
        }
        return true
    }
    val selected = state.selectedElementId
    if (selected != null) {
        if (event.key == Key.Delete || event.key == Key.Backspace) {
            deleteSelectedElement()
            return true
        }
        if (elementActions.onKey(selected, event.key)) return true
    }
    when (event.key) {
        Key.DirectionLeft -> showSlide(state.slide - 1)
        Key.DirectionRight -> showSlide(state.slide + 1)
        Key.One -> setActiveTool(CanvasTool.SELECT)
        Key.Two -> setActiveTool(CanvasTool.INK)
        Key.Three -> setActiveTool(CanvasTool.SHAPE)
        Key.Four -> startTextEditing()
        Key.Five -> onAdd()
        Key.P -> onPreview()
        else -> return false
    }
    return true
}
