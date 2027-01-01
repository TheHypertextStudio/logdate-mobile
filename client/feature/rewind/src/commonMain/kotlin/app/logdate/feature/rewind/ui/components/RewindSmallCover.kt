@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.MilestoneBorderColors
import app.logdate.feature.rewind.ui.RewindCoverPart
import app.logdate.feature.rewind.ui.detail.panelAccentBackground
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.rewindBrowsePart
import app.logdate.feature.rewind.ui.rewindCoverProportions
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.content.ImageScrimOverlay
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import app.logdate.util.formatDateLocalized
import app.logdate.util.toReadableDateShort
import coil3.compose.AsyncImage

/** Marks every Rewind cover, large or small. */
internal const val REWIND_COVER_TAG = "rewind_cover"

/** What a small cover shows of its week: one photo, or a few of the week's own words. */
private sealed interface SmallCoverArt {
    data class Photo(
        val uri: String,
    ) : SmallCoverArt

    data class Words(
        val text: String,
    ) : SmallCoverArt
}

private fun RewindPreviewUiState.smallCoverArt(): SmallCoverArt? =
    when (val lead = composePortalArtifacts(this).firstOrNull()) {
        is PortalArtifact.PhotoPrint -> SmallCoverArt.Photo(lead.uri)
        is PortalArtifact.NoteCard -> SmallCoverArt.Words(lead.text)
        is PortalArtifact.VoiceCard -> lead.transcript?.takeIf(String::isNotBlank)?.let(SmallCoverArt::Words)
        is PortalArtifact.RouteCard -> lead.primaryLocation?.takeIf(String::isNotBlank)?.let(SmallCoverArt::Words)
        null -> null
    }

/** The week's dates, with the year only when it isn't this year. */
@Composable
internal fun rewindDateLabel(rewind: RewindPreviewUiState): String {
    val today = LocalToday.current
    val showYear = rewind.start.year != today.year || rewind.end.year != today.year
    val start = if (showYear) formatDateLocalized(rewind.start) else rewind.start.toReadableDateShort(today)
    val end = if (showYear) formatDateLocalized(rewind.end) else rewind.end.toReadableDateShort(today)
    return if (start == end) start else "$start – $end"
}

/** Keeps each date on one line, so a narrow cover breaks between the dates. */
internal fun String.keepDatesWhole(): String = split(" – ").joinToString(" – ") { it.replace(' ', '\u00A0') }

/**
 * A week drawn as one small upright cover: its first photo or words, then [label] and [title] in the order the large cover has them.
 * [rewind] is null for a week with no saved story, which shows [emptyText] instead. [titleModifier] is for the title.
 */
@Composable
internal fun RewindSmallCover(
    rewind: RewindPreviewUiState?,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    emptyText: String? = null,
    onClickLabel: String? = null,
    titleModifier: Modifier = Modifier,
) {
    val art = remember(rewind) { rewind?.takeIf { it.rewindAvailable }?.smallCoverArt() }
    val available = rewind?.rewindAvailable == true
    val words =
        when {
            !available -> emptyText

            art is SmallCoverArt.Words -> art.text

            // A week with nothing to show still names itself.
            art == null && title == null -> rewind.title

            else -> null
        }
    val shape = MaterialTheme.shapes.large
    val scheme = MaterialTheme.colorScheme
    val container = if (available) panelAccentBackground(rewind.rewindId.hashCode()) else scheme.surfaceContainerHigh
    val content = if (available) Color.White else scheme.onSurface
    Box(
        modifier
            .rewindCoverProportions()
            .testTag(REWIND_COVER_TAG)
            .clip(shape)
            .background(container)
            .then(
                if (rewind?.milestone != null) {
                    Modifier.border(2.dp, Brush.linearGradient(MilestoneBorderColors), shape)
                } else {
                    Modifier
                },
            ).then(if (onClick != null) Modifier.clickableButton(onClickLabel = onClickLabel, onClick = onClick) else Modifier),
    ) {
        Presence(
            value = art as? SmallCoverArt.Photo,
            modifier = Modifier.matchParentSize().rewindBrowsePart(rewind, RewindCoverPart.Photo),
            axis = PresenceAxis.None,
        ) { photo ->
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = photo.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                ImageScrimOverlay(alphaStops = listOf(0f, 0f, 0.72f))
            }
        }
        Column(Modifier.fillMaxSize().padding(Spacing.md), verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs)) {
            // The words take what the title and label leave, and are cut off there.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Text(
                    words.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = content,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rewindBrowsePart(rewind, RewindCoverPart.Words),
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                modifier = Modifier.rewindBrowsePart(rewind, RewindCoverPart.Dates),
            )
            Presence(value = title) { text ->
                Box(Modifier.rewindBrowsePart(rewind, RewindCoverPart.Title)) {
                    Text(
                        text,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        color = content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = titleModifier,
                    )
                }
            }
        }
    }
}
