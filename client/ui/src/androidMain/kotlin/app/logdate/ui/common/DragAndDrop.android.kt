package app.logdate.ui.common

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.MimeTypeMap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropSourceModifierNode
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.toSize
import androidx.core.content.FileProvider
import app.logdate.client.media.storage.androidMediaFileResolver
import io.github.aakira.napier.Napier
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
actual fun Modifier.noteDragSource(text: String): Modifier =
    this.dragAndDropSource { _ ->
        DragAndDropTransferData(
            clipData = ClipData.newPlainText("note", text),
        )
    }

@OptIn(ExperimentalFoundationApi::class)
actual fun Modifier.batchDragSource(items: List<String>): Modifier =
    this.dragAndDropSource { _ ->
        val clipData = ClipData.newPlainText("batch", items.firstOrNull() ?: "")
        items.drop(1).forEach { item ->
            clipData.addItem(ClipData.Item(item))
        }
        DragAndDropTransferData(clipData = clipData)
    }

@OptIn(ExperimentalFoundationApi::class)
actual fun Modifier.noteDropTarget(onDrop: (String) -> Unit): Modifier {
    val target =
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val text =
                    event
                        .toAndroidDragEvent()
                        .clipData
                        ?.getItemAt(0)
                        ?.text
                        ?.toString()
                        ?: return false
                onDrop(text)
                return true
            }
        }
    return this.dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            event
                .toAndroidDragEvent()
                .clipDescription
                ?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true
        },
        target = target,
    )
}

actual fun Modifier.mediaDragSource(uris: List<String>): Modifier = this then MediaDragSourceElement(uris)

private data class MediaDragSourceElement(
    private val uris: List<String>,
) : ModifierNodeElement<MediaDragSourceNode>() {
    override fun create() = MediaDragSourceNode(uris)

    override fun update(node: MediaDragSourceNode) {
        node.uris = uris
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaDragSource"
        properties["uris"] = uris
    }
}

/**
 * Starts a system drag from [detectDragOut] rather than from the long press itself, which is what
 * the platform drag source does and what would take the hold away from selecting. The content's last
 * drawing follows the finger.
 */
private class MediaDragSourceNode(
    var uris: List<String>,
) : DelegatingNode(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private var picture: GraphicsLayer? = null

    private val source =
        delegate(
            DragAndDropSourceModifierNode {
                val drawn = picture ?: return@DragAndDropSourceModifierNode
                startDragAndDropTransfer(
                    transferData = currentValueOf(LocalContext).mediaTransferData(uris),
                    decorationSize = drawn.size.toSize(),
                    drawDragDecoration = { drawLayer(drawn) },
                )
            },
        )

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                detectDragOut { start -> if (uris.isNotEmpty()) source.requestDragAndDropTransfer(start) }
            },
        )
    }

    override fun onAttach() {
        picture = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        picture?.let(requireGraphicsContext()::releaseGraphicsLayer)
        picture = null
    }

    override fun ContentDrawScope.draw() {
        val layer = picture
        if (layer == null) {
            drawContent()
        } else {
            layer.record { this@draw.drawContent() }
            drawLayer(layer)
        }
    }
}

/** Every item another app may read as a file, or the references as plain text when none can be shared. */
private fun Context.mediaTransferData(uris: List<String>): DragAndDropTransferData {
    val files = uris.mapNotNull { uri -> shareableMediaUri(uri)?.let { shareable -> shareable to mediaMimeType(uri, shareable) } }
    if (files.isEmpty()) {
        return DragAndDropTransferData(clipData = ClipData.newPlainText("media", uris.joinToString("\n")))
    }
    val description = ClipDescription(LOGDATE_MEDIA_DRAG_LABEL, files.map { (_, mimeType) -> mimeType }.distinct().toTypedArray())
    val clipData = ClipData(description, ClipData.Item(files.first().first))
    files.drop(1).forEach { (shareable, _) -> clipData.addItem(ClipData.Item(shareable)) }
    return DragAndDropTransferData(clipData = clipData, flags = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ)
}

private fun Context.mediaMimeType(
    uri: String,
    shareable: Uri,
): String =
    contentResolver.getType(shareable)
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri))
        ?: "application/octet-stream"

/**
 * A content URI another app may read for [uri]. Content URIs pass through. App-private files, named
 * by path or by a `logdate-media://` reference, are exposed through the app's FileProvider. Anything
 * else returns null.
 */
private fun Context.shareableMediaUri(uri: String): Uri? {
    val parsed = Uri.parse(uri)
    if (parsed.scheme == "content") return parsed
    val path = androidMediaFileResolver(this).filePath(uri) ?: return null
    return runCatching {
        FileProvider.getUriForFile(this, "$packageName.provider", File(path))
    }.onFailure { error -> Napier.w("Media at $uri is outside the shareable folders", error) }
        .getOrNull()
}
