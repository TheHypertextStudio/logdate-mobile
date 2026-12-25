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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.logdate.feature.rewind.ui.MilestoneBorderColors
import app.logdate.feature.rewind.ui.detail.panelAccentBackground
import app.logdate.feature.rewind.ui.overview.RewindPreviewUiState
import app.logdate.feature.rewind.ui.rewindCoverProportions
import app.logdate.ui.common.clickableButton
import app.logdate.ui.common.formatting.LocalToday
import app.logdate.ui.content.ImageScrimOverlay
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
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
    val thisYear = LocalToday.current.year
    val showYear = rewind.start.year != thisYear || rewind.end.year != thisYear
    val start = if (showYear) formatDateLocalized(rewind.start) else rewind.start.toReadableDateShort()
    val end = if (showYear) formatDateLocalized(rewind.end) else rewind.end.toReadableDateShort()
    return if (start == end) start else "$start – $end"
}

/**
 * A week drawn as one small upright cover: its first photo or words, then [title] and [label].
 * [rewind] is null for a week whose story has not been loaded.
 */
@Composable
internal fun RewindSmallCover(
    rewind: RewindPreviewUiState?,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    title: String? = null,
    onClickLabel: String? = null,
) {
    val art = remember(rewind) { rewind?.takeIf { it.rewindAvailable }?.smallCoverArt() }
    val available = rewind?.rewindAvailable == true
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
        ContentSwap(art, Modifier.fillMaxSize()) { shown ->
            when (shown) {
                is SmallCoverArt.Photo -> {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = shown.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        ImageScrimOverlay(alphaStops = listOf(0f, 0f, 0.72f))
                    }
                }

                is SmallCoverArt.Words -> {
                    Text(
                        shown.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = content,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(Spacing.md),
                    )
                }

                null -> {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(Spacing.md),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.xs, Alignment.Bottom),
        ) {
            Presence(value = title) { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium,
                    color = content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(label, style = MaterialTheme.typography.labelLarge, color = content)
        }
    }
}
