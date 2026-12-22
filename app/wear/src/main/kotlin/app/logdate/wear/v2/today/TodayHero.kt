package app.logdate.wear.v2.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import app.logdate.client.domain.today.TodaySummary
import app.logdate.client.repository.journals.JournalNote
import app.logdate.ui.common.headingText
import app.logdate.ui.glyphs.LogDateGlyph
import app.logdate.ui.glyphs.vector
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.streak.Campfire
import app.logdate.ui.streak.CampfirePresentation
import app.logdate.ui.streak.campfireShortDescription
import app.logdate.wear.R
import app.logdate.wear.capture.Feeling
import app.logdate.wear.v2.moments.MomentGlance
import app.logdate.wear.v2.moments.formatClockDuration
import app.logdate.wear.v2.moments.momentClockTime
import app.logdate.wear.v2.theme.WearShapes
import app.logdate.wear.v2.ui.MarkTone
import app.logdate.wear.v2.ui.ShapeMark
import kotlinx.datetime.TimeZone
import kotlin.time.Duration

/** The campfire, held in Today's mark so the day's streak is the first thing on the watch. */
@Composable
internal fun TodayCampfire(campfire: CampfirePresentation) {
    ShapeMark(shape = WearShapes.Cookie9, tone = MarkTone.Primary, size = HERO_SIZE) {
        Campfire(
            phase = campfire.phase,
            size = campfire.size,
            modifier = Modifier.size(CAMPFIRE_SIZE).testTag(TodayTags.CAMPFIRE),
            waitingForToday = campfire.isWaitingForToday,
            contentDescription = campfireShortDescription(campfire),
        )
    }
}

/**
 * The day at a glance: how many moments, as a big number, then the day's feeling, places and voice
 * time as chips. A day with no moments yet says so instead.
 */
@Composable
internal fun DaySummary(
    summary: TodaySummary,
    feeling: Feeling?,
    modifier: Modifier = Modifier,
) {
    ContentSwap(
        targetState = summary,
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
        contentKey = { it.momentCount == 0 },
    ) { shown ->
        if (shown.momentCount == 0) {
            EmptyDay(feeling)
        } else {
            CountedDay(shown, feeling)
        }
    }
}

@Composable
private fun EmptyDay(feeling: Feeling?) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.wear_today_no_moments),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.headingText(),
        )
        Presence(value = feeling, axis = PresenceAxis.Vertical) { shown -> FeelingChip(shown, Modifier.padding(top = CHIP_GAP)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CountedDay(
    summary: TodaySummary,
    feeling: Feeling?,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { heading() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = summary.momentCount.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = scheme.primary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = pluralStringResource(R.plurals.wear_today_moments_label, summary.momentCount),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = CHIP_GAP),
            horizontalArrangement = PresenceArrangement.spacedBy(CHIP_GAP, Alignment.CenterHorizontally),
            verticalArrangement = PresenceArrangement.spacedBy(CHIP_GAP),
        ) {
            Presence(value = feeling, axis = PresenceAxis.Horizontal) { shown -> FeelingChip(shown) }
            Presence(value = summary.placeCount.takeIf { it > 0 }, axis = PresenceAxis.Horizontal) { places ->
                StatChip(
                    icon = Icons.Rounded.Place,
                    text = places.toString(),
                    description = pluralStringResource(R.plurals.wear_today_places, places, places),
                    container = scheme.tertiaryContainer,
                    content = scheme.onTertiaryContainer,
                )
            }
            Presence(value = summary.voiceDuration.takeIf { it > Duration.ZERO }, axis = PresenceAxis.Horizontal) { voice ->
                val time = formatClockDuration(voice)
                StatChip(
                    icon = LogDateGlyph.RECORD.vector(),
                    text = time,
                    description = stringResource(R.string.wear_today_voice, time),
                    container = scheme.secondaryContainer,
                    content = scheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun FeelingChip(
    feeling: Feeling,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.clip(CircleShape).background(scheme.primaryContainer).padding(CHIP_PADDING_HORIZONTAL, CHIP_PADDING_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${feeling.emoji} ${stringResource(feeling.labelRes)}",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun StatChip(
    icon: ImageVector,
    text: String,
    description: String,
    container: Color,
    content: Color,
) {
    Row(
        modifier = Modifier.clip(CircleShape).background(container).padding(CHIP_PADDING_HORIZONTAL, CHIP_PADDING_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ICON_GAP),
    ) {
        Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(CHIP_ICON_SIZE), tint = content)
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

/** The day's latest moment, on a card under the summary. */
@Composable
internal fun LatestMoment(
    note: JournalNote,
    timeZone: TimeZone,
    modifier: Modifier,
    transformation: SurfaceTransformation,
) {
    Card(
        modifier = modifier.fillMaxWidth().testTag(TodayTags.LATEST),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        transformation = transformation,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = momentClockTime(note.creationTimestamp, timeZone),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            MomentGlance(note)
        }
    }
}

private val HERO_SIZE = 76.dp
private val CAMPFIRE_SIZE = 46.dp
private val CHIP_GAP = 4.dp
private val ICON_GAP = 4.dp
private val CHIP_ICON_SIZE = 14.dp
private val CHIP_PADDING_HORIZONTAL = 10.dp
private val CHIP_PADDING_VERTICAL = 4.dp
