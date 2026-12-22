package app.logdate.feature.editor.ui.photovideo

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.logdate.ui.common.buttonRole
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.write_something_placeholder
import org.jetbrains.compose.resources.stringResource

/**
 * A wrapper container for a note editor
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun NoteEditorSurface(
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    children: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .animateContentSize()
                .widthIn(max = 600.dp)
                .heightIn(
                    min = if (isExpanded) 240.dp else 80.dp,
                    max = if (isExpanded) Int.MAX_VALUE.dp else 240.dp, // TODO: Use factor of screen size for max expanded height
                ).buttonRole(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
    ) {
        children()
    }
}

/**
 * An editor for text-based notes.
 *
 * Should be wrapped in a [NoteEditorSurface].
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun TextNoteEditor(
    textFieldState: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val keyboardOptions =
        remember {
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                autoCorrectEnabled = true,
            )
        }
    Box(
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Presence(visible = textFieldState.text.isEmpty(), axis = PresenceAxis.None) {
            Text(
                stringResource(Res.string.write_something_placeholder),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.offset(x = 16.dp, y = 16.dp),
            )
        }
        BasicTextField(
            modifier =
                Modifier
                    .padding(Spacing.lg)
                    .fillMaxSize(),
            enabled = enabled,
            state = textFieldState,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            keyboardOptions = keyboardOptions,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            interactionSource = interactionSource,
            decorator = { innerTextField ->
                innerTextField()
            },
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Preview
@Composable
private fun TextNoteEditorPreview() {
    NoteEditorSurface(
        true,
    ) {
        TextNoteEditor(
            textFieldState = TextFieldState(),
        )
    }
}
