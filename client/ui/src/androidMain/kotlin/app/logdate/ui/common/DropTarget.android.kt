package app.logdate.ui.common

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.platform.LocalContext

/** Names LogDate's own drags, so the Library can tell them from another app's. */
internal const val LOGDATE_MEDIA_DRAG_LABEL = "LogDate media"

@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun Modifier.dropTarget(
    accepts: (DragContents) -> Boolean,
    onActiveChanged: (Boolean) -> Unit,
    onDrop: (DroppedItems) -> Boolean,
): Modifier {
    val context = LocalContext.current
    // The target outlives recompositions, so it reads the latest callbacks rather than the first ones.
    val currentAccepts by rememberUpdatedState(accepts)
    val currentOnActiveChanged by rememberUpdatedState(onActiveChanged)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val target =
        remember(context) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) = currentOnActiveChanged(true)

                override fun onExited(event: DragAndDropEvent) = currentOnActiveChanged(false)

                override fun onEnded(event: DragAndDropEvent) = currentOnActiveChanged(false)

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    currentOnActiveChanged(false)
                    val dragEvent = event.toAndroidDragEvent()
                    val clip = dragEvent.clipData ?: return false
                    // Reading another app's file, even its type, needs this permission, and it ends
                    // when released.
                    val hasFiles = (0 until clip.itemCount).any { clip.getItemAt(it).uri != null }
                    val permissions = if (hasFiles) context.findActivity()?.requestDragAndDropPermissions(dragEvent) else null
                    return currentOnDrop(DroppedItems(clip.droppedItems(context)) { permissions?.release() })
                }
            }
        }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            event.toAndroidDragEvent().clipDescription?.let { currentAccepts(it.dragContents()) } == true
        },
        target = target,
    )
}

private fun ClipDescription.dragContents(): DragContents =
    DragContents(
        mimeTypes = (0 until mimeTypeCount).map(::getMimeType),
        isFromLogDate = label == LOGDATE_MEDIA_DRAG_LABEL,
    )

/** The items in this clip, each with the MIME type its file or description gives it. */
fun ClipData.droppedItems(context: Context): List<DroppedItem> =
    (0 until itemCount).map { index ->
        val item = getItemAt(index)
        val mimeType =
            item.uri?.let { context.contentResolver.getType(it) }
                ?: description?.getMimeType(index.coerceAtMost(description.mimeTypeCount - 1))
                ?: ClipDescription.MIMETYPE_TEXT_PLAIN
        DroppedItem(mimeType = mimeType, uri = item.uri?.toString(), text = item.text?.toString())
    }

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
