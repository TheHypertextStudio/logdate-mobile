package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.logdate.feature.postcards.model.CanvasElement
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_element_drawing
import logdate.client.feature.postcards.generated.resources.postcards_element_photo
import logdate.client.feature.postcards.generated.resources.postcards_move_down
import logdate.client.feature.postcards.generated.resources.postcards_move_left
import logdate.client.feature.postcards.generated.resources.postcards_move_right
import logdate.client.feature.postcards.generated.resources.postcards_move_up
import logdate.client.feature.postcards.generated.resources.postcards_size_larger
import logdate.client.feature.postcards.generated.resources.postcards_size_smaller
import logdate.client.feature.postcards.generated.resources.postcards_tool_shape
import logdate.client.feature.postcards.generated.resources.postcards_tool_sticker
import logdate.client.feature.postcards.generated.resources.postcards_turn_left
import logdate.client.feature.postcards.generated.resources.postcards_turn_right
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/** How far one step moves an element, in canvas units. */
internal const val ELEMENT_MOVE_STEP = 16f

internal const val ELEMENT_SCALE_STEP = 1.1f
internal const val ELEMENT_TURN_STEP = 15f

/**
 * Arranges postcard elements one step at a time, for people who can't drag, pinch or twist.
 *
 * [onBegin] runs before each step, so every step is one undoable change.
 */
class CanvasElementActions(
    private val onBegin: () -> Unit,
    private val onMove: (elementId: Uuid, dx: Float, dy: Float) -> Unit,
    private val onTransform: (elementId: Uuid, scaleDelta: Float, rotationDelta: Float) -> Unit,
) {
    fun move(
        elementId: Uuid,
        dx: Float,
        dy: Float,
    ) {
        onBegin()
        onMove(elementId, dx, dy)
    }

    fun transform(
        elementId: Uuid,
        scale: Float = 1f,
        rotation: Float = 0f,
    ) {
        onBegin()
        onTransform(elementId, scale, rotation)
    }
}

/** Arrow keys move the element, and plus and minus resize it. Returns false for any other key. */
internal fun CanvasElementActions.onKey(
    elementId: Uuid,
    key: Key,
): Boolean {
    when (key) {
        Key.DirectionUp -> move(elementId, 0f, -ELEMENT_MOVE_STEP)
        Key.DirectionDown -> move(elementId, 0f, ELEMENT_MOVE_STEP)
        Key.DirectionLeft -> move(elementId, -ELEMENT_MOVE_STEP, 0f)
        Key.DirectionRight -> move(elementId, ELEMENT_MOVE_STEP, 0f)
        Key.Plus, Key.Equals, Key.NumPadAdd -> transform(elementId, scale = ELEMENT_SCALE_STEP)
        Key.Minus, Key.NumPadSubtract -> transform(elementId, scale = 1f / ELEMENT_SCALE_STEP)
        else -> return false
    }
    return true
}

@Composable
internal fun rememberElementActions(viewModel: CanvasEditorViewModel): CanvasElementActions =
    remember(viewModel) {
        CanvasElementActions(
            onBegin = viewModel::beginGesture,
            onMove = viewModel::moveElement,
            onTransform = viewModel::transformElement,
        )
    }

/**
 * Names [element] for screen readers and offers its arranging steps as accessibility actions.
 */
@Composable
internal fun Modifier.canvasElementSemantics(
    element: CanvasElement,
    isSelected: Boolean,
    actions: CanvasElementActions?,
): Modifier {
    // A text element is already read by its own words.
    val name =
        when (element) {
            is CanvasElement.Photo -> stringResource(Res.string.postcards_element_photo)
            is CanvasElement.Text -> null
            is CanvasElement.Ink -> stringResource(Res.string.postcards_element_drawing)
            is CanvasElement.Shape -> stringResource(Res.string.postcards_tool_shape)
            is CanvasElement.Sticker -> stringResource(Res.string.postcards_tool_sticker)
        }
    val steps = actions?.steps(element.id).orEmpty()
    return semantics {
        name?.let { contentDescription = it }
        if (actions != null) {
            selected = isSelected
            customActions = steps
        }
    }
}

@Composable
private fun CanvasElementActions.steps(id: Uuid): List<CustomAccessibilityAction> =
    listOf(
        step(Res.string.postcards_move_up) { move(id, 0f, -ELEMENT_MOVE_STEP) },
        step(Res.string.postcards_move_down) { move(id, 0f, ELEMENT_MOVE_STEP) },
        step(Res.string.postcards_move_left) { move(id, -ELEMENT_MOVE_STEP, 0f) },
        step(Res.string.postcards_move_right) { move(id, ELEMENT_MOVE_STEP, 0f) },
        step(Res.string.postcards_size_larger) { transform(id, scale = ELEMENT_SCALE_STEP) },
        step(Res.string.postcards_size_smaller) { transform(id, scale = 1f / ELEMENT_SCALE_STEP) },
        step(Res.string.postcards_turn_left) { transform(id, rotation = -ELEMENT_TURN_STEP) },
        step(Res.string.postcards_turn_right) { transform(id, rotation = ELEMENT_TURN_STEP) },
    )

@Composable
private fun step(
    label: StringResource,
    action: () -> Unit,
): CustomAccessibilityAction =
    CustomAccessibilityAction(stringResource(label)) {
        action()
        true
    }
