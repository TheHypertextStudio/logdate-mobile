@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.rewind.ui.detail

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.logdate.shared.model.MediaGroupItem
import app.logdate.shared.model.PeriodBucket
import app.logdate.shared.model.TopListEntry
import app.logdate.shared.model.TopListKind
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import coil3.compose.AsyncImage
import logdate.client.feature.rewind.generated.resources.Res
import logdate.client.feature.rewind.generated.resources.rewind_breakdown_hint
import logdate.client.feature.rewind.generated.resources.rewind_breakdown_voice_memos
import logdate.client.feature.rewind.generated.resources.rewind_state_count_entries
import logdate.client.feature.rewind.generated.resources.rewind_state_count_photos
import logdate.client.feature.rewind.generated.resources.rewind_top_people_heading
import logdate.client.feature.rewind.generated.resources.rewind_top_places_heading
import logdate.client.feature.rewind.generated.resources.rewind_top_quotes_heading
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val PaperBackground = Color(0xFFFFF3E6)
private val StationeryPrint = Color(0xFFF9F1E5)
private val PlumInk = Color(0xFF49303F)
private val MutedPlumInk = Color(0xFF765667)
private val TerracottaAccent = Color(0xFFA85F4E)
private val DarkroomBackground = Color(0xFF1C1118)
private val CreamInk = Color(0xFFFFF3E6)

private val SpectrumPalette =
    listOf(
        Color(0xFF4F6375),
        Color(0xFF5C6E7E),
        Color(0xFF6F7D6E),
        Color(0xFF8B926E),
        Color(0xFFA89166),
        Color(0xFFC28E64),
        Color(0xFFD77C4E),
        Color(0xFFDF8A5A),
        Color(0xFFB55D47),
        Color(0xFF8C4A43),
        Color(0xFF604656),
        Color(0xFF443548),
    )

/**
 * Interactive warm-paper panel comparing ordered sub-periods (months of a year or days of a week).
 */
@Composable
internal fun PeriodBreakdownPanel(
    heading: String,
    subtitle: String,
    buckets: List<PeriodBucket>,
    modifier: Modifier = Modifier,
) {
    if (buckets.isEmpty()) return
    var selectedIndex by rememberSaveable(heading) { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, buckets.lastIndex)
    val selected = buckets[safeIndex]
    val maxVolume = buckets.maxOf { (it.entryCount + it.photoCount).coerceAtLeast(1) }.toFloat()

    Column(
        verticalArrangement = Arrangement.Center,
        modifier =
            modifier
                .fillMaxSize()
                .background(PaperBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 72.dp),
    ) {
        Column(modifier = Modifier.widthIn(max = 820.dp).align(Alignment.CenterHorizontally)) {
            Text(
                text = heading,
                style = MaterialTheme.typography.headlineLarge,
                color = PlumInk,
                fontWeight = FontWeight.SemiBold,
            )
            // The sequencer leaves the hint unset so the reader sees it in their own language.
            val hint = subtitle.ifBlank { stringResource(Res.string.rewind_breakdown_hint) }
            Spacer(Modifier.height(6.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                color = MutedPlumInk,
            )
            Spacer(Modifier.height(24.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth().height(152.dp),
            ) {
                buckets.forEachIndexed { index, bucket ->
                    val isSelected = index == safeIndex
                    val fraction = ((bucket.entryCount + bucket.photoCount).coerceAtLeast(1) / maxVolume).coerceIn(0.28f, 1f)
                    val color = SpectrumPalette[bucket.colorSeed.mod(SpectrumPalette.size)]
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier =
                            Modifier
                                .weight(if (isSelected) 2.1f else 1f)
                                .fillMaxHeight(fraction)
                                .clip(RoundedCornerShape(3.dp))
                                .background(color.copy(alpha = if (isSelected) 1f else 0.78f))
                                .selectable(selected = isSelected, role = Role.Tab) { selectedIndex = index }
                                .padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = bucket.shortLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = CreamInk,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Column(modifier = Modifier.animateContentSize()) {
                Row(
                    horizontalArrangement = PresenceArrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selected.label,
                        style = MaterialTheme.typography.headlineMedium,
                        color = PlumInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Presence(
                        value = selected.title.takeIf { it.isNotBlank() },
                        axis = PresenceAxis.Horizontal,
                    ) { shownTitle ->
                        Text(
                            text = shownTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = TerracottaAccent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = PresenceArrangement.spacedBy(16.dp)) {
                    Presence(visible = selected.entryCount > 0, axis = PresenceAxis.Horizontal) {
                        Text(
                            pluralStringResource(Res.plurals.rewind_state_count_entries, selected.entryCount, selected.entryCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = MutedPlumInk,
                        )
                    }
                    Presence(visible = selected.photoCount > 0, axis = PresenceAxis.Horizontal) {
                        Text(
                            pluralStringResource(Res.plurals.rewind_state_count_photos, selected.photoCount, selected.photoCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = MutedPlumInk,
                        )
                    }
                    Presence(visible = selected.audioCount > 0, axis = PresenceAxis.Horizontal) {
                        Text(
                            pluralStringResource(Res.plurals.rewind_breakdown_voice_memos, selected.audioCount, selected.audioCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = MutedPlumInk,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = selected.summary,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                    color = PlumInk.copy(alpha = 0.9f),
                )
                Presence(value = selected.quote.takeIf { it.isNotBlank() }) { shownQuote ->
                    Column {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "\u201C$shownQuote\u201D",
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                            fontStyle = FontStyle.Italic,
                            color = MutedPlumInk,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Paired photographic print cards rendered edge-to-edge on darkroom surfaces.
 */
@Composable
internal fun MediaGroupPanel(
    caption: String,
    items: List<MediaGroupItem>,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(DarkroomBackground)
                .padding(horizontal = 24.dp, vertical = 72.dp),
    ) {
        val wide = maxWidth >= 600.dp
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ContentSwap(
                    targetState = wide,
                    modifier = Modifier.fillMaxWidth(),
                ) { isWide ->
                    if (isWide) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.widthIn(max = 900.dp).fillMaxWidth(),
                        ) {
                            items.forEach { item ->
                                PrintCard(item = item, modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                        ) {
                            items.forEach { item ->
                                PrintCard(item = item, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            Presence(value = caption.takeIf { it.isNotBlank() }) { shownCaption ->
                Column {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = shownCaption,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                        color = CreamInk.copy(alpha = 0.86f),
                        modifier = Modifier.widthIn(max = 680.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PrintCard(
    item: MediaGroupItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(3.dp),
        color = StationeryPrint,
        shadowElevation = 8.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.altText.ifBlank { item.placeLabel }.ifBlank { item.title },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(210.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = item.placeLabel.ifBlank { item.title },
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    color = PlumInk,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = item.dateLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MutedPlumInk,
                )
            }
            Presence(value = item.quote.takeIf { it.isNotBlank() }) { shownQuote ->
                Column {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = shownQuote,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
                        color = PlumInk.copy(alpha = 0.86f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Ranked list on warm paper (`#FFF3E6`).
 */
@Composable
internal fun TopListPanel(
    kind: TopListKind,
    items: List<TopListEntry>,
    modifier: Modifier = Modifier,
) {
    val heading =
        when (kind) {
            TopListKind.PEOPLE -> stringResource(Res.string.rewind_top_people_heading)
            TopListKind.PLACES -> stringResource(Res.string.rewind_top_places_heading)
            TopListKind.QUOTES -> stringResource(Res.string.rewind_top_quotes_heading)
        }
    Column(
        verticalArrangement = Arrangement.Center,
        modifier =
            modifier
                .fillMaxSize()
                .background(PaperBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 72.dp),
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally).fillMaxWidth()) {
            Text(
                text = heading,
                style = MaterialTheme.typography.headlineLarge,
                color = PlumInk,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                items.forEach { item ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = PresenceArrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.titleLarge,
                                color = PlumInk,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Presence(
                                value = item.supportingLabel.takeIf { it.isNotBlank() },
                                axis = PresenceAxis.Horizontal,
                            ) { shownSupportingLabel ->
                                Text(
                                    text = shownSupportingLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TerracottaAccent,
                                    modifier = Modifier.alpha(0.95f),
                                )
                            }
                        }
                        Presence(value = item.detail.takeIf { it.isNotBlank() }) { shownDetail ->
                            Column {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = shownDetail,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp),
                                    color = MutedPlumInk,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
