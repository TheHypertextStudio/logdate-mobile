package app.logdate.feature.editor.ui.image

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import app.logdate.feature.editor.ui.text.rememberInlineMarkdownVisualTransformation
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_caption
import org.jetbrains.compose.resources.stringResource

@Suppress("ktlint:standard:function-naming")
@Composable
internal fun PhotoEditingControls(
    block: ImageBlockUiState,
    onBlockUpdated: (ImageBlockUiState) -> Unit,
    captionColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val colors = MaterialTheme.colorScheme
    val captionStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp)
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Value-based on purpose: the caption belongs to the editor's block state and returns through
        // the update callback, so a TextFieldState here would need two-way syncing that can drop
        // keystrokes when an older caption arrives. Moving the caption's TextFieldState into the block
        // state unblocks it, with the markdown styling as an OutputTransformation.
        @Suppress("DEPRECATION")
        BasicTextField(
            value = block.caption,
            visualTransformation = rememberInlineMarkdownVisualTransformation(),
            onValueChange = { onBlockUpdated(block.copy(caption = it)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            textStyle = captionStyle.copy(color = captionColor),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { input ->
                Box(Modifier.padding(vertical = 8.dp)) {
                    Presence(visible = block.caption.isEmpty(), axis = PresenceAxis.None) {
                        Text(
                            stringResource(Res.string.add_a_caption),
                            style = captionStyle,
                            color = captionColor.copy(alpha = 0.6f),
                        )
                    }
                    input()
                }
            },
        )
    }
}
