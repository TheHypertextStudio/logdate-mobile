@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.make_sticker
import org.jetbrains.compose.resources.stringResource

internal const val MAKE_STICKER_ACTION_TAG = "media_detail_make_sticker"
internal const val MAKE_STICKER_HEADER_TAG = "media_detail_make_sticker_header"

/** The Make a sticker icon, labelled for screen readers. */
@Composable
internal fun MakeStickerIcon() {
    Icon(Icons.Filled.ContentCut, contentDescription = stringResource(Res.string.make_sticker))
}
