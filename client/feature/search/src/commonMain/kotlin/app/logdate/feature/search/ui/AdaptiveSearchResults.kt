@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalFoundationApi::class)

package app.logdate.feature.search.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.client.media.MediaToMeasure
import app.logdate.client.repository.search.SearchContentType
import app.logdate.client.repository.search.SearchResult
import app.logdate.client.repository.search.SearchResultDetail
import app.logdate.client.repository.search.SearchResultKey
import app.logdate.client.repository.search.key
import app.logdate.ui.common.ClassicListItem
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.focusableWithRing
import app.logdate.ui.common.headingText
import app.logdate.ui.media.grid.MediaTile
import app.logdate.ui.media.grid.PhotoRows
import app.logdate.ui.media.grid.morePhotosDescription
import app.logdate.ui.media.grid.rememberPhotoShapes
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.search.rememberSearchHighlightStyle
import app.logdate.ui.search.toUniversalSearchResultUiState
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import app.logdate.util.toReadableDateShort
import coil3.compose.AsyncImage
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logdate.client.feature.search.generated.resources.Res
import logdate.client.feature.search.generated.resources.search_date_range
import logdate.client.feature.search.generated.resources.search_day_match_count
import logdate.client.feature.search.generated.resources.search_entry_count
import logdate.client.feature.search.generated.resources.search_more_in_day
import logdate.client.feature.search.generated.resources.search_result_count
import logdate.client.feature.search.generated.resources.search_section_collections
import logdate.client.feature.search.generated.resources.search_section_days
import logdate.client.feature.search.generated.resources.search_section_top_matches
import logdate.client.ui.generated.resources.search_result_show_actions
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

const val ADAPTIVE_SEARCH_RESULTS_TAG = "adaptive_search_results"
const val ADAPTIVE_SEARCH_TOP_MATCHES_TAG = "adaptive_search_top_matches"
const val ADAPTIVE_SEARCH_COLLECTIONS_TAG = "adaptive_search_collections"
const val ADAPTIVE_SEARCH_DAYS_TAG = "adaptive_search_days"

private const val MAX_LINES_PER_DAY = 3

/**
 * Search results arranged by what they are: people, places and journals first, then rewinds and
 * postcards with their covers, then entries grouped by day with their photos, stickers and
 * recordings.
 *
 * Each group sits in a tonal card of Material 3 list items, the same row anatomy the other search
 * results use.
 *
 * @param details The media, durations and covers of the results; a result with no entry shows only
 *   its text.
 * @param onResultClick Opens the destination of a single result.
 * @param onResultLongClick Opens the actions for a single result.
 * @param onOpenDay Opens the day a result belongs to.
 * @param selected The result or day shown in a preview beside the list, marked in the list.
 */
@Composable
fun AdaptiveSearchResults(
    groups: SearchResultGroups,
    details: Map<SearchResultKey, SearchResultDetail>,
    onResultClick: (SearchResult) -> Unit,
    onResultLongClick: (SearchResult) -> Unit,
    onOpenDay: (SearchResult) -> Unit,
    modifier: Modifier = Modifier,
    selected: SearchSelection? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag(ADAPTIVE_SEARCH_RESULTS_TAG),
        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        item(key = "result_count") {
            Text(
                text = pluralStringResource(Res.plurals.search_result_count, groups.total, groups.total),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Spacing.sm),
            )
        }
        if (groups.topMatches.isNotEmpty()) {
            item(key = "top_matches") {
                ResultGroup(stringResource(Res.string.search_section_top_matches), ADAPTIVE_SEARCH_TOP_MATCHES_TAG) {
                    groups.topMatches.forEach { result ->
                        EntityItem(result, details[result.key], selected.isResult(result), onResultClick, onResultLongClick)
                    }
                }
            }
        }
        if (groups.collections.isNotEmpty()) {
            item(key = "collections") {
                ResultGroup(stringResource(Res.string.search_section_collections), ADAPTIVE_SEARCH_COLLECTIONS_TAG) {
                    groups.collections.forEach { result ->
                        CollectionItem(result, details[result.key], selected.isResult(result), onResultClick, onResultLongClick)
                    }
                }
            }
        }
        if (groups.days.isNotEmpty()) {
            item(key = "days_heading") {
                SectionHeading(stringResource(Res.string.search_section_days), ADAPTIVE_SEARCH_DAYS_TAG)
            }
            items(groups.days, key = { "day_${it.date}" }) { day ->
                DayCard(day, details, selected, onResultClick, onResultLongClick, onOpenDay)
            }
        }
    }
}

@Composable
private fun SectionHeading(
    text: String,
    tag: String,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .headingText()
                .fillMaxWidth()
                .padding(top = Spacing.lg)
                .heightIn(min = 40.dp)
                .wrapContentHeight(Alignment.Bottom)
                .padding(bottom = Spacing.sm)
                .testTag(tag),
    )
}

/** A heading over a tonal card whose rows are the group's results. */
@Composable
private fun ResultGroup(
    title: String,
    tag: String,
    content: @Composable () -> Unit,
) {
    Column {
        SectionHeading(title, tag)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(vertical = Spacing.xs)) { content() }
        }
    }
}

@Composable
private fun EntityItem(
    result: SearchResult,
    detail: SearchResultDetail?,
    selected: Boolean,
    onClick: (SearchResult) -> Unit,
    onLongClick: (SearchResult) -> Unit,
) {
    val state = result.toUniversalSearchResultUiState(rememberSearchHighlightStyle())
    val supporting =
        when (detail) {
            is SearchResultDetail.Journal -> pluralStringResource(Res.plurals.search_entry_count, detail.entryCount, detail.entryCount)
            is SearchResultDetail.Person -> detail.relationshipLabel
            else -> null
        }
    val cover = (detail as? SearchResultDetail.Journal)?.coverUri ?: (detail as? SearchResultDetail.Person)?.photoUri
    ResultItem(
        result = result,
        title = state.contentText,
        supporting = supporting,
        typeLabel = stringResource(state.typeLabelKey),
        cover = cover,
        icon = state.typeIcon,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun CollectionItem(
    result: SearchResult,
    detail: SearchResultDetail?,
    selected: Boolean,
    onClick: (SearchResult) -> Unit,
    onLongClick: (SearchResult) -> Unit,
) {
    val state = result.toUniversalSearchResultUiState(rememberSearchHighlightStyle())
    val zone = TimeZone.currentSystemDefault()
    val (cover, supporting) =
        when (detail) {
            is SearchResultDetail.Rewind -> {
                detail.coverUri to
                    stringResource(
                        Res.string.search_date_range,
                        detail.start
                            .toLocalDateTime(zone)
                            .date
                            .toReadableDateShort(),
                        detail.end
                            .toLocalDateTime(zone)
                            .date
                            .toReadableDateShort(),
                    )
            }

            is SearchResultDetail.Postcard -> {
                detail.coverUri to
                    detail.modifiedAt
                        .toLocalDateTime(zone)
                        .date
                        .toReadableDateShort()
            }

            else -> {
                null to state.createdReadable
            }
        }
    ResultItem(
        result = result,
        title = state.contentText,
        supporting = supporting,
        typeLabel = stringResource(state.typeLabelKey),
        cover = cover,
        icon = state.typeIcon,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

/** One result as a Material 3 list item: a tonal cover or icon, the text, and the kind of result. */
@Composable
private fun ResultItem(
    result: SearchResult,
    title: AnnotatedString,
    supporting: String?,
    typeLabel: String,
    cover: String?,
    icon: ImageVector,
    selected: Boolean,
    onClick: (SearchResult) -> Unit,
    onLongClick: (SearchResult) -> Unit,
) {
    ClassicListItem(
        headlineContent = { Text(text = title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent =
            supporting?.takeIf { it.isNotBlank() }?.let { text ->
                { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            },
        leadingContent = { Cover(result.contentType, cover, icon, typeLabel, selected = selected) },
        colors = ListItemDefaults.colors(containerColor = selectedContainer(selected)),
        modifier =
            Modifier
                .padding(horizontal = Spacing.sm)
                .clip(MaterialTheme.shapes.large)
                .focusableWithRing()
                .clickableButton(
                    onLongClickLabel = stringResource(UiRes.string.search_result_show_actions),
                    onLongClick = { onLongClick(result) },
                ) { onClick(result) },
    )
}

/** A tonal square holding a cover image, or the icon of the kind of result when it has none. */
@Composable
internal fun Cover(
    type: SearchContentType,
    uri: String?,
    icon: ImageVector,
    label: String,
    size: Dp = 56.dp,
    selected: Boolean = false,
) {
    val (container, content) = type.tonalColors()
    val journal = type == SearchContentType.JOURNAL
    Surface(
        color =
            when {
                journal -> MaterialTheme.colorScheme.tertiary
                selected -> MaterialTheme.colorScheme.surface
                else -> container
            },
        contentColor = if (journal) MaterialTheme.colorScheme.onTertiary else content,
        shape = if (journal) RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp) else MaterialTheme.shapes.medium,
        modifier = if (journal) Modifier.size(width = size * 0.75f, height = size) else Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            ContentSwap(targetState = uri, contentAlignment = Alignment.Center, label = "SearchCover") { shownUri ->
                if (shownUri != null) {
                    AsyncImage(
                        model = shownUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(imageVector = icon, contentDescription = label)
                }
            }
        }
    }
}

/** The container of a list row: the selected tone when it is the one previewed, otherwise the card behind it. */
@Composable
private fun selectedContainer(selected: Boolean): Color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent

private fun SearchSelection?.isResult(result: SearchResult): Boolean = this is SearchSelection.Result && key == result.key

@Composable
private fun SearchContentType.tonalColors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        SearchContentType.JOURNAL, SearchContentType.REWIND, SearchContentType.PERSON -> {
            scheme.primaryContainer to scheme.onPrimaryContainer
        }

        SearchContentType.TRANSCRIPTION, SearchContentType.AMBIENT_SOUND, SearchContentType.PLACE -> {
            scheme.tertiaryContainer to scheme.onTertiaryContainer
        }

        SearchContentType.MEDIA_CAPTION -> {
            scheme.surfaceContainerHigh to scheme.onSurface
        }

        SearchContentType.TEXT_NOTE, SearchContentType.STICKER, SearchContentType.POSTCARD -> {
            scheme.secondaryContainer to scheme.onSecondaryContainer
        }
    }
}

/** One day's matches in a tonal card: the date, photo and sticker thumbnails, then a line for each other match. */
@Composable
private fun DayCard(
    day: SearchDayGroup,
    details: Map<SearchResultKey, SearchResultDetail>,
    selected: SearchSelection?,
    onResultClick: (SearchResult) -> Unit,
    onResultLongClick: (SearchResult) -> Unit,
    onOpenDay: (SearchResult) -> Unit,
) {
    val highlight = rememberSearchHighlightStyle()
    val pictures = day.results.filter { details[it.key].hasArt() }
    val lines = day.results.filterNot { details[it.key].hasArt() }
    val daySelected = selected is SearchSelection.Day && selected.date == day.date
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (daySelected && selected.highlight == null) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
            ),
        modifier = Modifier.fillMaxWidth().testTag("adaptive_search_day_${day.date}"),
    ) {
        ClassicListItem(
            headlineContent = { Text(formatDateLocalized(day.date), style = MaterialTheme.typography.titleMedium) },
            trailingContent = {
                Text(
                    text = pluralStringResource(Res.plurals.search_day_match_count, day.results.size, day.results.size),
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.focusableWithRing().clickableButton { onOpenDay(day.results.first()) },
        )
        Presence(value = pictures.takeIf { it.isNotEmpty() }) { shownPictures ->
            DayPictures(
                results = shownPictures,
                details = details,
                onClick = onResultClick,
                onLongClick = onResultLongClick,
                onShowMore = { onOpenDay(day.results.first()) },
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            )
        }
        lines.take(MAX_LINES_PER_DAY).forEach { result ->
            DayLine(
                result,
                details[result.key],
                highlight,
                daySelected && selected.highlight == result.key,
                onResultClick,
                onResultLongClick,
            )
        }
        Presence(visible = lines.size > MAX_LINES_PER_DAY) {
            TextButton(onClick = { onOpenDay(day.results.first()) }, modifier = Modifier.padding(start = Spacing.sm)) {
                Text(stringResource(Res.string.search_more_in_day, lines.size - MAX_LINES_PER_DAY))
            }
        }
    }
}

/** One row of the day's photos, videos and stickers. The last one counts what doesn't fit, and opens the day. */
@Composable
private fun DayPictures(
    results: List<SearchResult>,
    details: Map<SearchResultKey, SearchResultDetail>,
    onClick: (SearchResult) -> Unit,
    onLongClick: (SearchResult) -> Unit,
    onShowMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shapes =
        rememberPhotoShapes(
            remember(results, details) {
                results.mapNotNull { result ->
                    when (val detail = details[result.key]) {
                        is SearchResultDetail.Image -> MediaToMeasure(detail.uri, isVideo = false)
                        is SearchResultDetail.Video -> MediaToMeasure(detail.uri, isVideo = true)
                        else -> null
                    }
                }
            },
        )
    PhotoRows(
        items = results,
        key = { it.key },
        shape = { shapes.shapeOf(details[it.key].artUri()) },
        photoHeight = 72.dp,
        modifier = modifier,
        isReady = shapes.isReady,
        maxRows = 1,
    ) { result, shorterSidePx, hidden ->
        val detail = details[result.key]
        val description = if (hidden > 0) morePhotosDescription(hidden) else result.content
        MediaTile(
            mediaRef = detail.artUri().orEmpty(),
            isVideo = detail is SearchResultDetail.Video,
            action =
                Modifier
                    .semantics { contentDescription = description }
                    .clickableButton(
                        onLongClickLabel = stringResource(UiRes.string.search_result_show_actions),
                        onLongClick = { onLongClick(result) },
                    ) { if (hidden > 0) onShowMore() else onClick(result) },
            shorterSidePx = shorterSidePx,
            hidden = hidden,
            contentScale = if (detail is SearchResultDetail.Sticker) ContentScale.Fit else ContentScale.Crop,
        )
    }
}

private fun SearchResultDetail?.artUri(): String? =
    when (this) {
        is SearchResultDetail.Image -> uri
        is SearchResultDetail.Video -> uri
        is SearchResultDetail.Sticker -> imageUri
        else -> null
    }

@Composable
private fun DayLine(
    result: SearchResult,
    detail: SearchResultDetail?,
    highlight: SpanStyle,
    selected: Boolean,
    onClick: (SearchResult) -> Unit,
    onLongClick: (SearchResult) -> Unit,
) {
    val state = result.toUniversalSearchResultUiState(highlight)
    val durationMs = (detail as? SearchResultDetail.Audio)?.durationMs
    ClassicListItem(
        headlineContent = { Text(state.contentText, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(imageVector = state.typeIcon, contentDescription = stringResource(state.typeLabelKey)) },
        trailingContent =
            durationMs?.takeIf { it > 0 }?.let { ms ->
                { Text(formatDuration(ms), style = MaterialTheme.typography.labelMedium) }
            },
        colors = ListItemDefaults.colors(containerColor = selectedContainer(selected)),
        modifier =
            Modifier
                .focusableWithRing()
                .clickableButton(
                    onLongClickLabel = stringResource(UiRes.string.search_result_show_actions),
                    onLongClick = { onLongClick(result) },
                ) { onClick(result) },
    )
}

private fun SearchResultDetail?.hasArt(): Boolean =
    this is SearchResultDetail.Image || this is SearchResultDetail.Video || this is SearchResultDetail.Sticker

/** Formats a length in milliseconds as minutes and seconds, such as `0:48`. */
internal fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}
