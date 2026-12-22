package app.logdate.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** One item in a drag from another app: a file reference, some text, or both. */
data class DroppedItem(
    val mimeType: String,
    val uri: String?,
    val text: String?,
)

/**
 * What a drag is known to hold before it is dropped.
 *
 * @property isFromLogDate whether the drag started in LogDate, so its files are here already.
 */
data class DragContents(
    val mimeTypes: List<String>,
    val isFromLogDate: Boolean = false,
) {
    /** Whether files are being dragged, and not only text or a link. */
    val hasFiles: Boolean
        get() =
            mimeTypes.any(::isMediaMimeType) ||
                (PLAIN_TEXT !in mimeTypes && mimeTypes.any { it == URI_LIST || !it.startsWith("text/") })

    private companion object {
        const val PLAIN_TEXT = "text/plain"

        /** Apps that share a file by its address alone describe it this way. */
        const val URI_LIST = "text/uri-list"
    }
}

/** Whether [mimeType] names a photo, video or recording. */
fun isMediaMimeType(mimeType: String): Boolean = MEDIA_MIME_PREFIXES.any(mimeType::startsWith)

/** The start of every MIME type that names a photo, video or recording. */
val MEDIA_MIME_PREFIXES = listOf("image/", "video/", "audio/")

/**
 * What was dropped. Another app's files can be read only until [release], so whoever takes a drop
 * calls it once the files have been copied, or at once when there is nothing to copy.
 */
class DroppedItems(
    val items: List<DroppedItem>,
    private val onRelease: () -> Unit = {},
) {
    fun release() = onRelease()
}

/**
 * Lets people drop files and text from other apps here. Works on Android and in desktop windows.
 *
 * On a computer a dropped folder arrives as the files inside it.
 *
 * @param accepts whether a drag is welcome, asked when it starts. One that isn't is ignored.
 * @param onActiveChanged called as a welcome drag moves over this element and away again.
 * @param onDrop takes what was dropped and answers whether any of it was used.
 */
@Composable
expect fun Modifier.dropTarget(
    accepts: (DragContents) -> Boolean,
    onActiveChanged: (Boolean) -> Unit,
    onDrop: (DroppedItems) -> Boolean,
): Modifier

/** Outlines this element while something welcome is dragged over it. */
@Composable
fun Modifier.dropHighlight(
    active: Boolean,
    shape: Shape,
): Modifier {
    val strength by animateFloatAsState(if (active) 1f else 0f, label = "dropHighlight")
    if (strength == 0f) return this
    return border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = strength), shape)
}
