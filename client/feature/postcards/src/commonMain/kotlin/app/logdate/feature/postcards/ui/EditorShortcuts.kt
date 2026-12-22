package app.logdate.feature.postcards.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.runtime.Composable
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
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_arrange
import logdate.client.feature.postcards.generated.resources.postcards_tool_add
import logdate.client.feature.postcards.generated.resources.postcards_tool_color
import logdate.client.feature.postcards.generated.resources.postcards_tool_draw
import logdate.client.feature.postcards.generated.resources.postcards_tool_slides
import logdate.client.feature.postcards.generated.resources.postcards_tool_text
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun toolActions(
    state: CanvasEditorState,
    hasMaterialBeside: Boolean,
    onPanel: (EditorPanel) -> Unit,
    onText: () -> Unit,
    onDraw: () -> Unit,
    onArrange: () -> Unit,
): List<EditorAction> {
    val isCarousel = state.document.frame.format == CanvasFormat.CAROUSEL
    val hasPhotos = state.document.elements.any { it is CanvasElement.Photo }
    return listOfNotNull(
        EditorAction(Icons.Outlined.AddPhotoAlternate, stringResource(Res.string.postcards_tool_add)) {
            onPanel(EditorPanel.MATERIAL)
        }.takeUnless { hasMaterialBeside },
        EditorAction(Icons.Outlined.TextFields, stringResource(Res.string.postcards_tool_text), onClick = onText),
        EditorAction(Icons.Outlined.Draw, stringResource(Res.string.postcards_tool_draw), onClick = onDraw),
        if (isCarousel) {
            EditorAction(Icons.Outlined.ViewCarousel, stringResource(Res.string.postcards_tool_slides)) { onPanel(EditorPanel.SLIDES) }
        } else {
            EditorAction(
                Icons.Outlined.AutoAwesomeMosaic,
                stringResource(Res.string.postcards_arrange),
                isEnabled = hasPhotos,
                onClick = onArrange,
            )
        },
        EditorAction(Icons.Outlined.Palette, stringResource(Res.string.postcards_tool_color)) { onPanel(EditorPanel.COLOR) },
    )
}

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
