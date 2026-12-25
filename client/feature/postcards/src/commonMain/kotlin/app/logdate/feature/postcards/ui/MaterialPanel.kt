package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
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
 * Tapping something adds it.
 *
 * @param isReplacing the next photo tapped takes the place of the selected one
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
) {
    var chosenSource by rememberSaveable { mutableStateOf<MaterialSource?>(null) }
    val sources = MaterialSource.entries.filter { it != MaterialSource.STICKERS || stickers.isNotEmpty() }
    val source =
        chosenSource?.takeIf { it in sources } ?: if (day == null || day.isEmpty) MaterialSource.ALL_PHOTOS else MaterialSource.THIS_DAY

    Surface(
        modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = PanelElevation,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    sources.forEach { option ->
                        FilterChip(
                            selected = option == source,
                            onClick = { chosenSource = option },
                            label = { Text(stringResource(option.label), maxLines = 1) },
                        )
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
            ContentSwap(source, Modifier.weight(1f)) { shown ->
                val photos =
                    when (shown) {
                        MaterialSource.THIS_DAY -> day?.photos.orEmpty()
                        MaterialSource.ALL_PHOTOS -> allPhotos
                        MaterialSource.STICKERS -> emptyList()
                    }
                val shapes = rememberPhotoShapes(remember(photos) { photos.map { MediaToMeasure(it.mediaUri, isVideo = false) } })
                BoxWithConstraints {
                    val isRoomy = maxHeight >= TallPanel && maxWidth >= WidePanel
                    PhotoGrid(
                        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.lg),
                        photoHeight = if (isRoomy) PhotoGridDefaults.Photos else PhotoGridDefaults.SmallPhotos,
                        isReady = shapes.isReady,
                    ) {
                        when (shown) {
                            MaterialSource.THIS_DAY -> {
                                dayItems(day, shapes, usedUris, onPhoto, onWords)
                            }

                            MaterialSource.ALL_PHOTOS -> {
                                if (allPhotos.isEmpty()) {
                                    wide(key = "empty") {
                                        PanelNote(stringResource(Res.string.postcards_photos_empty))
                                    }
                                }
                                photoItems(allPhotos, shapes, usedUris, onPhoto)
                            }

                            MaterialSource.STICKERS -> {
                                photos(stickers, key = { it.id.toString() }, shape = { 1f }) { sticker, tileModifier, _ ->
                                    val name = sticker.label ?: stringResource(Res.string.postcards_tool_sticker)
                                    AsyncImage(
                                        model = sticker.imageUri,
                                        contentDescription = name,
                                        contentScale = ContentScale.Fit,
                                        modifier =
                                            tileModifier
                                                .clip(MaterialTheme.shapes.medium)
                                                .clickableButton { onSticker(sticker) }
                                                .padding(Spacing.sm),
                                    )
                                }
                            }
                        }
                    }
                }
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
    day: DayMaterial?,
    shapes: PhotoShapes,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
    onWords: (String) -> Unit,
) {
    if (day == null || day.isEmpty) {
        wide(key = "empty") { PanelNote(stringResource(Res.string.postcards_day_empty)) }
        return
    }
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

@Composable
private fun PanelNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = Spacing.lg),
    )
}

/** A panel this large, such as half of an open foldable, has room for photos at their usual size, two to a row. */
private val TallPanel = 560.dp
private val WidePanel = 380.dp
