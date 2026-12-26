package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.media.MediaToMeasure
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.headingText
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.media.grid.PhotoGrid
import app.logdate.ui.media.grid.PhotoGridDefaults
import app.logdate.ui.media.grid.PhotoGridScope
import app.logdate.ui.media.grid.PhotoShapes
import app.logdate.ui.media.grid.rememberPhotoShapes
import app.logdate.ui.media.mediaDescription
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import coil3.compose.AsyncImage
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_all_photos
import logdate.client.feature.postcards.generated.resources.postcards_day_empty
import logdate.client.feature.postcards.generated.resources.postcards_on_canvas
import logdate.client.feature.postcards.generated.resources.postcards_photos_empty
import logdate.client.feature.postcards.generated.resources.postcards_pick_replacement
import logdate.client.feature.postcards.generated.resources.postcards_shelf_stickers
import logdate.client.feature.postcards.generated.resources.postcards_this_day
import logdate.client.feature.postcards.generated.resources.postcards_tool_sticker
import logdate.client.ui.generated.resources.common_close
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/** Where the things to put on a canvas come from. */
internal enum class MaterialSource {
    THIS_DAY,
    ALL_PHOTOS,
    STICKERS,
}

/**
 * What can go on the canvas: the day's photos, words, voice notes and places, then every other photo.
 * Tapping something adds it. It goes on a surface that floats.
 *
 * @param isReplacing the next photo tapped takes the place of the selected one
 * @param wholeHeight how tall the panel is while no tool takes some of its height. Its photos keep the size they have
 * then, so they stay in place as a tool opens.
 * @param onClose shown as a close button, or null where the panel is always open
 */
@Composable
internal fun MaterialPanel(
    day: DayMaterial?,
    allPhotos: List<MemoryPhoto>,
    stickers: List<StickerShelfItem>,
    usedUris: Set<String>,
    isReplacing: Boolean,
    onPhoto: (MemoryPhoto) -> Unit,
    onWords: (String) -> Unit,
    onSticker: (StickerShelfItem) -> Unit,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    wholeHeight: Dp? = null,
) {
    var chosenSource by rememberSaveable { mutableStateOf<MaterialSource?>(null) }
    val sources = MaterialSource.entries.filter { it != MaterialSource.STICKERS || stickers.isNotEmpty() }
    val source =
        chosenSource?.takeIf { it in sources } ?: if (day == null || day.isEmpty) MaterialSource.ALL_PHOTOS else MaterialSource.THIS_DAY

    Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm)) {
                    MaterialSource.entries.forEach { option ->
                        Presence(visible = option in sources, axis = PresenceAxis.Horizontal) {
                            FilterChip(
                                selected = option == source,
                                onClick = { chosenSource = option },
                                label = { Text(stringResource(option.label), maxLines = 1) },
                            )
                        }
                    }
                }
                Presence(value = onClose, axis = PresenceAxis.Horizontal) { close ->
                    IconButton(onClick = close) { Icon(Icons.Filled.Close, stringResource(UiRes.string.common_close)) }
                }
            }
            Presence(visible = isReplacing) {
                Text(
                    stringResource(Res.string.postcards_pick_replacement),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
            }
            val shelf =
                when (source) {
                    MaterialSource.THIS_DAY -> Shelf.Day(day?.takeUnless { it.isEmpty })
                    MaterialSource.ALL_PHOTOS -> Shelf.Photos(allPhotos)
                    MaterialSource.STICKERS -> Shelf.Stickers(stickers)
                }
            ContentSwap(shelf, Modifier.weight(1f), contentKey = Shelf::kind) { shown ->
                val emptyNote = shown.emptyNote
                if (emptyNote == null) {
                    ShelfGrid(shown, wholeHeight, usedUris, onPhoto, onWords, onSticker)
                } else {
                    Text(
                        stringResource(emptyNote),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    )
                }
            }
        }
    }
}

/** What there is to pick from in one place. */
private sealed interface Shelf {
    /** What makes this another shelf rather than the same one with more on it. */
    val kind: Any

    /** What to say when there is nothing on it. */
    val emptyNote: StringResource?

    data class Day(
        val day: DayMaterial?,
    ) : Shelf {
        override val kind get() = MaterialSource.THIS_DAY to day?.day
        override val emptyNote get() = Res.string.postcards_day_empty.takeIf { day == null }
    }

    data class Photos(
        val photos: List<MemoryPhoto>,
    ) : Shelf {
        override val kind get() = MaterialSource.ALL_PHOTOS to photos.isEmpty()
        override val emptyNote get() = Res.string.postcards_photos_empty.takeIf { photos.isEmpty() }
    }

    data class Stickers(
        val stickers: List<StickerShelfItem>,
    ) : Shelf {
        override val kind get() = MaterialSource.STICKERS
        override val emptyNote get() = null
    }
}

@Composable
private fun ShelfGrid(
    shelf: Shelf,
    wholeHeight: Dp?,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
    onWords: (String) -> Unit,
    onSticker: (StickerShelfItem) -> Unit,
) {
    val photos =
        when (shelf) {
            is Shelf.Day -> shelf.day?.photos.orEmpty()
            is Shelf.Photos -> shelf.photos
            is Shelf.Stickers -> emptyList()
        }
    val shapes = rememberPhotoShapes(remember(photos) { photos.map { MediaToMeasure(it.mediaUri, isVideo = false) } })
    BoxWithConstraints {
        val height = wholeHeight ?: maxHeight
        val isRoomy = height >= TallPanel && maxWidth >= WidePanel
        PhotoGrid(
            contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.lg),
            photoHeight = if (isRoomy) PhotoGridDefaults.Photos else PhotoGridDefaults.SmallPhotos,
            panelHeight = height,
            isReady = shapes.isReady,
        ) {
            when (shelf) {
                is Shelf.Day -> shelf.day?.let { dayItems(it, shapes, usedUris, onPhoto, onWords) }
                is Shelf.Photos -> photoItems(shelf.photos, shapes, usedUris, onPhoto)
                is Shelf.Stickers -> stickerItems(shelf.stickers, onSticker)
            }
        }
    }
}

private val MaterialSource.label
    get() =
        when (this) {
            MaterialSource.THIS_DAY -> Res.string.postcards_this_day
            MaterialSource.ALL_PHOTOS -> Res.string.postcards_all_photos
            MaterialSource.STICKERS -> Res.string.postcards_shelf_stickers
        }

private val DayMaterial.isEmpty: Boolean get() = photos.isEmpty() && words.isEmpty() && places.isEmpty()

private fun PhotoGridScope.dayItems(
    day: DayMaterial,
    shapes: PhotoShapes,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
    onWords: (String) -> Unit,
) {
    wide(key = "date") {
        Text(
            formatDateLocalized(day.day),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = Spacing.xs).headingText(),
        )
    }
    photoItems(day.photos, shapes, usedUris, onPhoto)
    cards(day.words, key = { it.id.toString() }, columns = 1) { words, cardModifier ->
        WordsRow(words.text, if (words.isSpoken) Icons.Outlined.Mic else Icons.AutoMirrored.Outlined.Notes, cardModifier) {
            onWords(words.text)
        }
    }
    cards(day.places, key = { "place-$it" }, columns = 1) { place, cardModifier ->
        WordsRow(place, Icons.Outlined.Place, cardModifier) { onWords(place) }
    }
}

private fun PhotoGridScope.photoItems(
    photos: List<MemoryPhoto>,
    shapes: PhotoShapes,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
) = photos(photos, key = { it.mediaUri }, shape = { it.aspectRatio ?: shapes.shapeOf(it.mediaUri) }) { photo, tileModifier, shorterSidePx ->
    val isUsed = photo.mediaUri in usedUris
    val name = photoName(photo)
    val used = stringResource(Res.string.postcards_on_canvas)
    MediaTile(
        mediaRef = photo.mediaUri,
        isVideo = false,
        modifier = tileModifier,
        action =
            Modifier
                .semantics {
                    contentDescription = name
                    if (isUsed) stateDescription = used
                }.clickableButton { onPhoto(photo) },
        shorterSidePx = shorterSidePx,
        isUsed = isUsed,
    )
}

private fun PhotoGridScope.stickerItems(
    stickers: List<StickerShelfItem>,
    onSticker: (StickerShelfItem) -> Unit,
) = photos(stickers, key = { it.id.toString() }, shape = { 1f }) { sticker, tileModifier, _ ->
    AsyncImage(
        model = sticker.imageUri,
        contentDescription = sticker.label ?: stringResource(Res.string.postcards_tool_sticker),
        contentScale = ContentScale.Fit,
        modifier =
            tileModifier
                .clip(MaterialTheme.shapes.medium)
                .clickableButton { onSticker(sticker) }
                .padding(Spacing.sm),
    )
}

/** What a screen reader calls [photo]. */
@Composable
internal fun photoName(photo: MemoryPhoto): String = mediaDescription(isVideo = false, photo.altText, photo.caption, photo.takenAt)

@Composable
private fun WordsRow(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.fillMaxWidth().padding(Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A panel this large, such as half of an open foldable, has room for photos at their usual size, two to a row. */
private val TallPanel = 560.dp
private val WidePanel = 380.dp
