@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.stickers.maker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.logdate.client.stickerkit.StickerImage
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.feature.stickers.maker.StickerMakerState
import app.logdate.shared.model.stickers.StickerStyle
import app.logdate.ui.theme.Spacing
import logdate.client.feature.stickers.generated.resources.Res
import logdate.client.feature.stickers.generated.resources.cd_sticker_preview
import logdate.client.feature.stickers.generated.resources.sticker_maker_save
import logdate.client.feature.stickers.generated.resources.sticker_maker_saving
import logdate.client.feature.stickers.generated.resources.sticker_maker_styling_hint
import org.jetbrains.compose.resources.stringResource

internal const val SAVE_TAG = "sticker_save"

@Composable
internal fun StickerStylingContent(
    state: StickerMakerState.Styling,
    actions: StickerMakerActions,
) {
    StickerMakerStage(
        preview = { StickerPreview(state.bitmap, state.outline, state.style, Modifier.padding(Spacing.xl)) },
        controls = {
            Text(
                text = stringResource(Res.string.sticker_maker_styling_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = actions.onSave, modifier = Modifier.fillMaxWidth().testTag(SAVE_TAG)) {
                Text(stringResource(Res.string.sticker_maker_save))
            }
        },
    )
}

@Composable
internal fun StickerSavingContent(state: StickerMakerState.Saving) {
    StickerMakerStage(
        preview = { StickerPreview(state.bitmap, state.outline, state.style, Modifier.padding(Spacing.xl)) },
        controls = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(stringResource(Res.string.sticker_maker_saving), style = MaterialTheme.typography.bodyLarge)
            }
        },
    )
}

/** The cut-out as it will look, drawn from memory and sized by its own proportions. */
@Composable
internal fun StickerPreview(
    bitmap: ImageBitmap,
    outline: StickerOutline,
    style: StickerStyle,
    modifier: Modifier = Modifier,
) {
    StickerImage(
        bitmap = bitmap,
        outline = outline,
        style = style,
        contentDescription = stringResource(Res.string.cd_sticker_preview),
        modifier = modifier.aspectRatio(aspectRatioOf(bitmap.width, bitmap.height)),
    )
}

/** Width over height, with legacy 0 × 0 artwork treated as square and extreme strips limited. */
internal fun aspectRatioOf(
    width: Int,
    height: Int,
): Float {
    if (width <= 0 || height <= 0) return 1f
    return (width.toFloat() / height).coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
}

private const val MIN_ASPECT_RATIO = 0.2f
private const val MAX_ASPECT_RATIO = 5f
