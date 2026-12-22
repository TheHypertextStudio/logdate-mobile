package app.logdate.feature.postcards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Check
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
import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.focusableWithRing
import app.logdate.ui.common.headingText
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
    val source = chosenSource?.takeIf { it in sources } ?: if (day == null) MaterialSource.ALL_PHOTOS else MaterialSource.THIS_DAY

    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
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
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(88.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    when (shown) {
                        MaterialSource.THIS_DAY -> {
                            dayItems(day, usedUris, onPhoto, onWords)
                        }

                        MaterialSource.ALL_PHOTOS -> {
                            if (allPhotos.isEmpty()) wide("empty") { PanelNote(stringResource(Res.string.postcards_photos_empty)) }
                            photoItems(allPhotos, usedUris, onPhoto)
                        }

                        MaterialSource.STICKERS -> {
                            items(stickers, key = { it.id.toString() }) { sticker ->
                                val name = sticker.label ?: stringResource(Res.string.postcards_tool_sticker)
                                AsyncImage(
                                    model = sticker.imageUri,
                                    contentDescription = name,
                                    contentScale = ContentScale.Fit,
                                    modifier =
                                        Modifier
                                            .aspectRatio(1f)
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

private val MaterialSource.label
    get() =
        when (this) {
            MaterialSource.THIS_DAY -> Res.string.postcards_this_day
            MaterialSource.ALL_PHOTOS -> Res.string.postcards_all_photos
            MaterialSource.STICKERS -> Res.string.postcards_shelf_stickers
        }

private fun LazyGridScope.dayItems(
    day: DayMaterial?,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
    onWords: (String) -> Unit,
) {
    if (day == null || (day.photos.isEmpty() && day.words.isEmpty())) {
        wide("empty") { PanelNote(stringResource(Res.string.postcards_day_empty)) }
        if (day == null) return
    }
    wide("date") {
        Text(
            formatDateLocalized(day.day),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = Spacing.xs).headingText(),
        )
    }
    photoItems(day.photos, usedUris, onPhoto)
    items(day.words, key = { it.id.toString() }, span = { GridItemSpan(maxLineSpan) }) { words ->
        WordsRow(words.text, if (words.isSpoken) Icons.Outlined.Mic else Icons.AutoMirrored.Outlined.Notes) { onWords(words.text) }
    }
    items(day.places, key = { "place-$it" }, span = { GridItemSpan(maxLineSpan) }) { place ->
        WordsRow(place, Icons.Outlined.Place) { onWords(place) }
    }
}

private fun LazyGridScope.photoItems(
    photos: List<MemoryPhoto>,
    usedUris: Set<String>,
    onPhoto: (MemoryPhoto) -> Unit,
) = items(photos, key = { it.mediaUri }) { photo -> PhotoTile(photo, photo.mediaUri in usedUris) { onPhoto(photo) } }

private fun LazyGridScope.wide(
    key: String,
    content: @Composable () -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun PhotoTile(
    photo: MemoryPhoto,
    isUsed: Boolean,
    onClick: () -> Unit,
) {
    val name = mediaDescription(isVideo = false, photo.altText, photo.caption, photo.takenAt)
    val used = stringResource(Res.string.postcards_on_canvas)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.medium)
            .focusableWithRing()
            .clickableButton(onClick = onClick)
            .semantics {
                contentDescription = name
                if (isUsed) stateDescription = used
            },
    ) {
        AsyncImage(photo.mediaUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Presence(visible = isUsed, axis = PresenceAxis.None, modifier = Modifier.align(Alignment.BottomEnd)) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(Spacing.xs).size(20.dp),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, Modifier.padding(3.dp))
            }
        }
    }
}

@Composable
private fun WordsRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
