package app.logdate.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import java.io.File
import java.net.URI
import java.net.URLConnection

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
actual fun Modifier.dropTarget(
    accepts: (DragContents) -> Boolean,
    onActiveChanged: (Boolean) -> Unit,
    onDrop: (DroppedItems) -> Boolean,
): Modifier {
    val currentAccepts by rememberUpdatedState(accepts)
    val currentOnActiveChanged by rememberUpdatedState(onActiveChanged)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val target =
        remember {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) = currentOnActiveChanged(true)

                override fun onExited(event: DragAndDropEvent) = currentOnActiveChanged(false)

                override fun onEnded(event: DragAndDropEvent) = currentOnActiveChanged(false)

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    currentOnActiveChanged(false)
                    val items =
                        when (val data = event.dragData()) {
                            is DragData.FilesList -> droppedFiles(data.readFiles().map { File(URI(it)) })
                            is DragData.Text -> listOf(DroppedItem("text/plain", uri = null, text = data.readText()))
                            else -> emptyList()
                        }
                    return items.isNotEmpty() && currentOnDrop(DroppedItems(items))
                }
            }
        }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            when (event.dragData()) {
                // What the files are is not known until they are dropped.
                is DragData.FilesList -> currentAccepts(DragContents(listOf("application/octet-stream")))

                is DragData.Text -> currentAccepts(DragContents(listOf("text/plain")))

                else -> false
            }
        },
        target = target,
    )
}

/** [files] with every folder replaced by the files inside it. Hidden files are left out. */
internal fun droppedFiles(files: List<File>): List<DroppedItem> =
    files
        .flatMap { file -> file.walkTopDown().onEnter { it == file || !it.isHidden }.filter { it.isFile && !it.isHidden } }
        .map { file ->
            DroppedItem(
                mimeType = URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream",
                uri = file.toURI().toString(),
                text = null,
            )
        }
