@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.location.timeline.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.logdate.client.media.MediaToMeasure
import app.logdate.client.text.asString
import app.logdate.ui.common.clickableButton
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.media.grid.PhotoRows
import app.logdate.ui.media.grid.morePhotosDescription
import app.logdate.ui.media.grid.rememberPhotoShapes
import kotlin.uuid.Uuid

/** Whether it is a photo or video that can be shown as a picture. */
internal val HistoryMemoryUi.isPicture: Boolean
    get() = (kind == HistoryMemoryKind.Image || kind == HistoryMemoryKind.Video) && thumbnailUri != null

/**
 * The photos and videos of a visit or a place, laid out like the app's other photos.
 *
 * @param photoHeight About how tall a row is.
 * @param onShowMore Shows the photos past [maxRows].
 */
@Composable
internal fun HistoryPhotoRows(
    pictures: List<HistoryMemoryUi>,
    photoHeight: Dp,
    maxRows: Int,
    onOpenMemory: (Uuid) -> Unit,
    onShowMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shapes =
        rememberPhotoShapes(
            remember(pictures) {
                pictures.map { MediaToMeasure(it.thumbnailUri.orEmpty(), isVideo = it.kind == HistoryMemoryKind.Video) }
            },
        )
    PhotoRows(
        items = pictures,
        key = { it.id },
        shape = { shapes.shapeOf(it.thumbnailUri) },
        photoHeight = photoHeight,
        modifier = modifier,
        isReady = shapes.isReady,
        maxRows = maxRows,
    ) { memory, shorterSidePx, hidden ->
        val description = if (hidden > 0) morePhotosDescription(hidden) else memory.title.asString()
        MediaTile(
            mediaRef = memory.thumbnailUri.orEmpty(),
            isVideo = memory.kind == HistoryMemoryKind.Video,
            action =
                Modifier
                    .semantics { contentDescription = description }
                    .clickableButton { if (hidden > 0) onShowMore() else onOpenMemory(memory.id) },
            shorterSidePx = shorterSidePx,
            hidden = hidden,
        )
    }
}
