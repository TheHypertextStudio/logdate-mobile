@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.editor.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import app.logdate.feature.editor.ui.text.rememberInlineMarkdownVisualTransformation
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.mediaScrim
import app.logdate.ui.theme.onMediaScrim
import logdate.client.feature.editor.generated.resources.Res
import logdate.client.feature.editor.generated.resources.add_a_caption
import logdate.client.ui.generated.resources.common_delete
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

@Suppress("ktlint:standard:function-naming")
@Composable
fun DeleteMediaButton(
    onClick: () -> Unit,
    contentDescription: String = stringResource(UiRes.string.common_delete),
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        modifier = modifier.padding(12.dp),
    ) {
        Icon(
            painter = PlatformIcons.delete(),
            contentDescription = contentDescription,
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
fun OverlayCaptionField(
    caption: String,
    onCaptionChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onMediaScrim,
) {
    // Value-based on purpose: the caption belongs to the editor's block state and returns through
    // the update callback, so a TextFieldState here would need two-way syncing that can drop
    // keystrokes when an older caption arrives. Moving the caption's TextFieldState into the block
    // state unblocks it, with the markdown styling as an OutputTransformation.
    @Suppress("DEPRECATION")
    BasicTextField(
        value = caption,
        visualTransformation = rememberInlineMarkdownVisualTransformation(),
        onValueChange = onCaptionChanged,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
        cursorBrush = SolidColor(color),
        decorationBox = { inner ->
            Presence(visible = caption.isEmpty(), axis = PresenceAxis.None) {
                Text(
                    stringResource(Res.string.add_a_caption),
                    color = color.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            inner()
        },
        maxLines = 3,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Overlay area that combines a dark gradient scrim with the caption text field.
 * Place this at the bottom of a [Box] containing the media content.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun MediaOverlayCaptionArea(
    caption: String,
    onCaptionChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.mediaScrim),
                    ),
                ).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        OverlayCaptionField(caption = caption, onCaptionChanged = onCaptionChanged)
    }
}
