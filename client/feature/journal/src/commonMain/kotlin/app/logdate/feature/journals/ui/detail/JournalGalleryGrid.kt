@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.journals.ui.detail

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.logdate.client.media.MediaToMeasure
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.media.grid.PhotoGrid
import app.logdate.ui.media.grid.rememberPhotoShapes
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.theme.Spacing
import app.logdate.ui.workspace.LocalWorkspaceBottomInset
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The photos and videos in a journal, in the app's photo grid. */
@Composable
fun JournalGalleryGrid(
    mediaEntries: List<EntryDisplayData>,
    onOpenEntry: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pictures = remember(mediaEntries) { mediaEntries.mapNotNull { it.asPicture() } }
    val shapes = rememberPhotoShapes(remember(pictures) { pictures.map { it.media } })
    PhotoGrid(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = Spacing.sm + LocalWorkspaceBottomInset.current),
        isReady = shapes.isReady,
    ) {
        photos(pictures, key = { it.id }, shape = { shapes.shapeOf(it.media.reference) }) { picture, tileModifier, shorterSidePx ->
            val description = mediaDescription(picture.media.isVideo, picture.altText, picture.caption, picture.takenAt)
            MediaTile(
                mediaRef = picture.media.reference,
                isVideo = picture.media.isVideo,
                modifier = tileModifier,
                action = Modifier.semantics { contentDescription = description }.clickableButton { onOpenEntry(picture.id) },
                shorterSidePx = shorterSidePx,
                transition = Modifier.openedPageBounds(TransitionKeys.noteViewerTransition(picture.id), remeasureToBounds = true),
            )
        }
    }
}

/** A photo or video entry, as the gallery shows it. */
private data class GalleryPicture(
    val id: Uuid,
    val media: MediaToMeasure,
    val altText: String,
    val caption: String,
    val takenAt: Instant,
)

private fun EntryDisplayData.asPicture(): GalleryPicture? =
    when (this) {
        is EntryDisplayData.ImageEntry -> GalleryPicture(id, MediaToMeasure(mediaRef, isVideo = false), altText, caption, timestamp)
        is EntryDisplayData.VideoEntry -> GalleryPicture(id, MediaToMeasure(mediaRef, isVideo = true), altText, caption, timestamp)
        else -> null
    }
