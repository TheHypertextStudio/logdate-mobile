package app.logdate.feature.editor.ui.blocks

import androidx.compose.runtime.staticCompositionLocalOf
import app.logdate.feature.editor.ui.camera.CapturedMediaType
import app.logdate.feature.editor.ui.editor.CameraBlockUiState
import app.logdate.feature.editor.ui.editor.EntryBlockUiState
import app.logdate.feature.editor.ui.editor.ImageBlockUiState
import kotlin.uuid.Uuid

internal const val MAKE_STICKER_MENU_TAG = "memory_make_sticker"

/**
 * The host's Make a sticker action for photos in the editor, or null where stickers are not
 * offered. `editorEntry` provides it once, so the editor's block tree needs no extra parameter.
 */
internal val LocalEditorMakeSticker = staticCompositionLocalOf<((String, Uuid?) -> Unit)?> { null }

/**
 * The photo a memory block can become a sticker from: a chosen or saved photo, or a photo just
 * taken with the camera, which stays a camera block until the entry is saved. Null for anything else.
 */
internal fun stickerSourceUri(block: EntryBlockUiState): String? =
    when (block) {
        is ImageBlockUiState -> block.uri
        is CameraBlockUiState -> block.uri?.takeIf { block.mediaType == CapturedMediaType.PHOTO }
        else -> null
    }
