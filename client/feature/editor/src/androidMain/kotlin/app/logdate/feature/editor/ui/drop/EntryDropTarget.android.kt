package app.logdate.feature.editor.ui.drop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.logdate.client.media.ManagedMediaPublicationCustody
import app.logdate.client.media.MediaManager
import app.logdate.ui.common.dropTarget
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
actual fun Modifier.entryDropTarget(
    onText: (String) -> Unit,
    onMediaImported: (EntryMediaImport) -> Unit,
    onActiveChanged: (Boolean) -> Unit,
): Modifier {
    val context = LocalContext.current
    val mediaManager: MediaManager = koinInject()
    val publicationCustody: ManagedMediaPublicationCustody = koinInject()
    val scope = rememberCoroutineScope()
    return dropTarget(
        accepts = { drag -> drag.mimeTypes.any(::acceptsDroppedMimeType) },
        onActiveChanged = onActiveChanged,
        onDrop = { dropped ->
            val drop = routeDroppedItems(dropped.items)
            drop.texts.forEach(onText)
            if (drop.mediaUris.isEmpty()) {
                dropped.release()
            } else {
                scope.launch {
                    try {
                        onMediaImported(importIntoEntry(context, mediaManager, publicationCustody, drop.mediaUris))
                    } finally {
                        dropped.release()
                    }
                }
            }
            drop.mediaUris.isNotEmpty() || drop.texts.isNotEmpty()
        },
    )
}
