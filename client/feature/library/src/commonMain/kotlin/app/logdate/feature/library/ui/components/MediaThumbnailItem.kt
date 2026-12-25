package app.logdate.feature.library.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryMediaItem
import app.logdate.feature.library.ui.arrange.HandwrittenPage
import app.logdate.feature.postcards.ui.CanvasCoverPicture
import app.logdate.ui.common.ContextMenuArea
import app.logdate.ui.common.ContextMenuItem
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.mediaDragSource
import app.logdate.ui.common.transitions.TransitionKeys
import app.logdate.ui.common.transitions.openedPageBounds
import app.logdate.ui.media.grid.PhotoCorner
import app.logdate.ui.media.grid.PhotoTile
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.notes.NoteAudioThumbnail
import app.logdate.ui.notes.NoteMediaImage
import app.logdate.ui.notes.NoteMediaKind
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.cd_library_audio
import logdate.client.feature.library.generated.resources.cd_library_carousel
import logdate.client.feature.library.generated.resources.cd_library_handwriting
import logdate.client.feature.library.generated.resources.cd_library_photo
import logdate.client.feature.library.generated.resources.cd_library_postcard
import logdate.client.feature.library.generated.resources.cd_library_sticker
import logdate.client.feature.library.generated.resources.cd_library_video
import logdate.client.feature.library.generated.resources.library_pick
import logdate.client.feature.library.generated.resources.library_unpick
import org.jetbrains.compose.resources.stringResource
import kotlin.uuid.Uuid

/**
 * A single thumbnail in the media grid, displaying an image preview with a video badge overlay
 * when the item is a video. The tile grows into the photo or video's own page when it opens.
 *
 * A tap calls [onItemClick] and holding calls [onItemHold]. A picked thumbnail draws a little
 * smaller, with rounder corners and a check, and keeps its place in the grid. Something that can't be
 * picked, such as a postcard, fades and takes no taps while other things are.
 *
 * [modifier] sets its size. The picture is cropped only where that differs from the photo's own shape.
 *
 * @param isPicking Whether anything in the grid is picked, so a tap picks or unpicks.
 * @param isOpen Whether this item is open beside the grid. It is outlined.
 * @param draggedUris What leaves for another app when this thumbnail is dragged out.
 * @param shorterSidePx About how large the thumbnail's shorter side is drawn, so the picture is read
 *   at one of a few sizes instead of again for every small change in the row it sits in.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun MediaThumbnailItem(
    item: LibraryMediaItem,
    onItemClick: (Uuid) -> Unit,
    contextMenuItems: List<ContextMenuItem> = emptyList(),
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
    isPicking: Boolean = isSelected,
    isOpen: Boolean = false,
    onItemHold: ((Uuid) -> Unit)? = null,
    draggedUris: List<String> = listOf(item.uri),
    shorterSidePx: Int? = null,
) {
    val isEnabled = item.canBePicked || !isPicking
    val pickLabel = stringResource(Res.string.library_pick)
    val unpickLabel = stringResource(Res.string.library_unpick)

    // Holding picks the item, so the menu opens on right-click only.
    ContextMenuArea(items = contextMenuItems, openOnLongPress = false) {
        PhotoTile(
            modifier = modifier,
            transition = Modifier.openedPageBounds(TransitionKeys.libraryMediaTransition(item.uid)),
            isPicked = isSelected,
            isOpen = isOpen,
            isEnabled = isEnabled,
            isVideo = item.isVideo,
            action =
                Modifier
                    .semantics {
                        if (isPicking && item.canBePicked) {
                            selected = isSelected
                        } else if (isOpen) {
                            selected = true
                        }
                    }.clickableButton(
                        enabled = isEnabled,
                        onClickLabel =
                            if (!isPicking) {
                                null
                            } else if (isSelected) {
                                unpickLabel
                            } else {
                                pickLabel
                            },
                        onLongClickLabel = pickLabel.takeIf { onItemHold != null && !isSelected },
                        onLongClick = onItemHold?.let { hold -> { hold(item.uid) } },
                        onClick = { onItemClick(item.uid) },
                    ).then(if (item.uri.isEmpty()) Modifier else Modifier.mediaDragSource(draggedUris)),
        ) {
            val capturedAt =
                remember(item.timestamp) {
                    formatDateLocalized(item.timestamp.toLocalDateTime(TimeZone.currentSystemDefault()).date)
                }
            val description =
                stringResource(
                    when {
                        item.canvas?.isCarousel == true -> Res.string.cd_library_carousel
                        item.canvas != null -> Res.string.cd_library_postcard
                        item.sticker != null -> Res.string.cd_library_sticker
                        item.isHandwriting -> Res.string.cd_library_handwriting
                        item.isAudio -> Res.string.cd_library_audio
                        item.isVideo -> Res.string.cd_library_video
                        else -> Res.string.cd_library_photo
                    },
                    capturedAt,
                )
            ContentSwap(
                targetState = item,
                contentKey = { listOf(it.canvas != null, it.sticker != null, it.isHandwriting, it.isAudio) },
            ) { shown ->
                val canvas = shown.canvas
                val sticker = shown.sticker
                if (canvas != null) {
                    CanvasCoverPicture(
                        cover = canvas,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                // Many are on paper about as light as the Library behind them.
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(PhotoCorner))
                                .clearAndSetSemantics { contentDescription = description },
                    )
                } else if (sticker != null) {
                    StickerTile(sticker, description)
                } else if (shown.isHandwriting) {
                    HandwrittenPage(
                        noteId = item.uid,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(PhotoCorner))
                                .clearAndSetSemantics { contentDescription = description },
                    )
                } else if (shown.isAudio) {
                    // A recording shows its own waveform and length, not a stock audio-file icon.
                    NoteAudioThumbnail(
                        mediaRef = item.uri,
                        durationMs = item.durationMs,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = description,
                    )
                } else {
                    NoteMediaImage(
                        mediaRef = item.uri,
                        kind = if (item.isVideo) NoteMediaKind.Video else NoteMediaKind.Photo,
                        contentDescription = description,
                        modifier = Modifier.fillMaxSize(),
                        compact = true,
                        showVideoBadge = false,
                        shorterSidePx = shorterSidePx,
                    )
                }
            }
            Presence(
                visible = item.canvas?.isCarousel == true,
                modifier = Modifier.align(Alignment.TopEnd),
                axis = PresenceAxis.None,
            ) {
                // At the top, because words are usually at the bottom. Its paper can have any color.
                Icon(
                    painter = PlatformIcons.carousel(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .padding(Spacing.xs)
                            .size(24.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                            .padding(Spacing.xs),
                )
            }
        }
    }
}
